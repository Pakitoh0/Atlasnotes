use axum::{
    body::Body,
    extract::{DefaultBodyLimit, State},
    http::{HeaderMap, StatusCode},
    response::{Html, IntoResponse, Response},
    routing::{get, post},
    Json, Router,
};
use base64::{engine::general_purpose::URL_SAFE_NO_PAD as B64, Engine};
use rcgen::generate_simple_self_signed;
use rcgen::PublicKeyData;
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::future::IntoFuture;
use std::{
    collections::VecDeque,
    fs::File,
    io::{self, Read, Write},
    sync::{Arc, Mutex},
    time::{Duration, Instant},
};
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    net::TcpListener,
    time::timeout,
};
use tokio_rustls::{
    rustls::{pki_types::PrivatePkcs8KeyDer, ServerConfig},
    TlsAcceptor,
};

const WEB: &str = "127.0.0.1:18765";
const ORIGIN: &str = "http://127.0.0.1:18765";
const LIMIT: usize = 65536;
fn secret() -> io::Result<String> {
    let mut bytes = [0; 24];
    File::open("/dev/urandom")?.read_exact(&mut bytes)?;
    Ok(B64.encode(bytes))
}

struct Session {
    browser_code: Option<String>,
    token: String,
    expires: Instant,
    last_web: Option<Instant>,
    closed: bool,
    snapshot: Value,
    seq: u64,
    next: u64,
    queue: VecDeque<Value>,
}
type Shared = Arc<Mutex<Session>>;
fn allowed(h: &HeaderMap, api: bool) -> bool {
    h.get("host").is_some_and(|v| v == WEB)
        && (!api || h.get("origin").is_some_and(|v| v == ORIGIN))
}
async fn home(h: HeaderMap) -> Response {
    if !allowed(&h, false) {
        return StatusCode::FORBIDDEN.into_response();
    }
    Html(include_str!("../web/index.html")).into_response()
}
async fn script(h: HeaderMap) -> Response {
    if !allowed(&h, false) {
        return StatusCode::FORBIDDEN.into_response();
    }
    (
        [("content-type", "text/javascript; charset=utf-8")],
        include_str!("../web/app.js"),
    )
        .into_response()
}
fn valid(points: &Value) -> bool {
    points.as_array().is_some_and(|p| {
        (2..=1024).contains(&p.len())
            && p.iter().all(|v| {
                v.as_array().is_some_and(|a| {
                    a.len() == 2
                        && a.iter()
                            .all(|n| n.as_f64().is_some_and(|x| x.abs() <= 1_000_000.0))
                })
            })
    })
}
async fn api(
    State(state): State<Shared>,
    h: HeaderMap,
    Json(req): Json<Value>,
) -> Result<Json<Value>, StatusCode> {
    if !allowed(&h, true) {
        return Err(StatusCode::FORBIDDEN);
    }
    let mut s = state.lock().unwrap();
    if let Some(code) = req["code"].as_str() {
        if s.browser_code.as_deref() != Some(code) || Instant::now() >= s.expires {
            return Err(StatusCode::FORBIDDEN);
        }
        s.browser_code = None;
        s.last_web = Some(Instant::now());
        return Ok(Json(json!({"token":s.token})));
    }
    if s.browser_code.is_some()
        || h.get("authorization").and_then(|v| v.to_str().ok()) != Some(s.token.as_str())
    {
        return Err(StatusCode::UNAUTHORIZED);
    }
    if s.closed {
        return Err(StatusCode::GONE);
    }
    s.last_web = Some(Instant::now());
    if req["close"] == true {
        s.closed = true;
        s.queue.clear();
        s.snapshot = Value::Null;
        return Ok(Json(json!({"closed":true})));
    }
    if let Some(points) = req.get("points") {
        if s.snapshot["edit"] != true {
            return Err(StatusCode::FORBIDDEN);
        }
        if !valid(points) {
            return Err(StatusCode::BAD_REQUEST);
        }
        if s.queue.len() >= 16 {
            return Err(StatusCode::TOO_MANY_REQUESTS);
        }
        let id = s.next;
        s.next += 1;
        s.queue.push_back(json!({"id":id,"points":points}));
        return Ok(Json(json!({"queued":id})));
    }
    Ok(Json(if req["seq"] == s.seq {
        json!({"seq":s.seq})
    } else {
        json!({"seq":s.seq,"board":s.snapshot})
    }))
}
async fn tablet(
    listener: TcpListener,
    tls: TlsAcceptor,
    key: String,
    state: Shared,
) -> io::Result<()> {
    let (tcp, _) = timeout(Duration::from_secs(180), listener.accept()).await??;
    tcp.set_nodelay(true)?;
    let mut stream = timeout(Duration::from_secs(6), tls.accept(tcp)).await??;
    let mut paired = false;
    loop {
        let msg = timeout(Duration::from_secs(6), async {
            let size = stream.read_u32().await? as usize;
            if !(1..=LIMIT).contains(&size) {
                return Err(io::Error::other("tamaño inválido"));
            }
            let mut data = vec![0; size];
            stream.read_exact(&mut data).await?;
            serde_json::from_slice::<Value>(&data).map_err(|_| io::Error::other("JSON inválido"))
        })
        .await??;
        if !paired {
            if msg["v"] != 1
                || msg["pair"] != key
                || Instant::now() >= state.lock().unwrap().expires
            {
                return Err(io::Error::other("autorización rechazada"));
            }
            paired = true;
        } else if msg.get("ink").is_some() {
            let mut s = state.lock().unwrap();
            s.snapshot = msg;
            s.seq += 1;
        }
        let op = {
            let mut s = state.lock().unwrap();
            let expired = s.last_web.map_or_else(
                || Instant::now() >= s.expires,
                |at| at.elapsed() > Duration::from_secs(6),
            );
            if s.closed || expired {
                return Ok(());
            }
            s.queue.pop_front().unwrap_or(json!({}))
        };
        let data = serde_json::to_vec(&json!({"v":1,"op":op}))?;
        timeout(Duration::from_secs(6), async {
            stream.write_u32(data.len() as u32).await?;
            stream.write_all(&data).await
        })
        .await??;
    }
}
#[tokio::main(flavor = "current_thread")]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    let web = TcpListener::bind(WEB).await?;
    let usb = TcpListener::bind("127.0.0.1:8766").await?;
    let cert = generate_simple_self_signed(vec!["localhost".to_string()])?;
    let pin = B64.encode(Sha256::digest(cert.signing_key.subject_public_key_info()));
    let private = PrivatePkcs8KeyDer::from(cert.signing_key.serialize_der());
    let config = ServerConfig::builder_with_provider(
        tokio_rustls::rustls::crypto::aws_lc_rs::default_provider().into(),
    )
    .with_safe_default_protocol_versions()?
    .with_no_client_auth()
    .with_single_cert(vec![cert.cert.der().clone()], private.into())?;
    let pair = secret()?;
    let browser = secret()?;
    let shared = Arc::new(Mutex::new(Session {
        browser_code: Some(browser.clone()),
        token: secret()?,
        expires: Instant::now() + Duration::from_secs(180),
        last_web: None,
        closed: false,
        snapshot: Value::Null,
        seq: 0,
        next: 1,
        queue: VecDeque::new(),
    }));
    let router=Router::new().route("/",get(home)).route("/app.js",get(script)).route("/api",post(api))
        .layer(DefaultBodyLimit::max(LIMIT))
        .layer(axum::middleware::map_response(|mut r:Response<Body>|async move{
            let h=r.headers_mut();
            h.insert("content-security-policy","default-src 'none'; script-src 'self'; connect-src 'self'; style-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'".parse().unwrap());
            h.insert("cache-control","no-store".parse().unwrap());
            h.insert("x-content-type-options","nosniff".parse().unwrap());
            r
        })).with_state(shared.clone());
    let mut tty = File::options().write(true).open("/dev/tty")?;
    writeln!(tty,"AtlasNotes Dual · {ORIGIN}\nTablet  {pin}.{pair}\nWeb     {browser}\nCaduca en 3 minutos. Ctrl+C para cerrar.")?;
    tokio::select! {
        result=axum::serve(web,router).into_future()=>result?,
        result=tablet(usb,TlsAcceptor::from(Arc::new(config)),pair,shared)=>result?,
        _=tokio::signal::ctrl_c()=>{},
    }
    Ok(())
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn rejects_other_origins_and_hosts() {
        let mut h = HeaderMap::new();
        h.insert("host", WEB.parse().unwrap());
        assert!(!allowed(&h, true));
        h.insert("origin", ORIGIN.parse().unwrap());
        assert!(allowed(&h, true));
        h.insert("host", "evil.example".parse().unwrap());
        assert!(!allowed(&h, true));
    }
    #[test]
    fn limits_input() {
        assert!(valid(&json!([[1, 2], [3, 4]])));
        assert!(!valid(&json!([[1, 2], [3, 1000001]])));
        assert!(!valid(&json!([[1, "2"], [3, 4]])));
        assert!(!valid(&json!(vec![[1, 2]; 1025])));
    }
}

#[cfg(test)]
mod session_tests {
    use super::*;
    fn fixture() -> (Shared, HeaderMap) {
        let session = Arc::new(Mutex::new(Session {
            browser_code: Some("example".to_string()),
            token: "test-session".to_string(),
            expires: Instant::now() + Duration::from_secs(30),
            last_web: None,
            closed: false,
            snapshot: Value::Null,
            seq: 0,
            next: 1,
            queue: VecDeque::new(),
        }));
        let mut headers = HeaderMap::new();
        headers.insert("host", WEB.parse().unwrap());
        headers.insert("origin", ORIGIN.parse().unwrap());
        (session, headers)
    }
    #[tokio::test]
    async fn one_editor_and_revocation() {
        let (s, mut h) = fixture();
        let login = json!({"code":"example"});
        let attempt = api(State(s.clone()), h.clone(), Json(login.clone()))
            .await
            .unwrap();
        assert_eq!(attempt.0["token"], "test-session");
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(login))
                .await
                .unwrap_err(),
            StatusCode::FORBIDDEN
        );
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(json!({})))
                .await
                .unwrap_err(),
            StatusCode::UNAUTHORIZED
        );
        h.insert("authorization", "test-session".parse().unwrap());
        let points = json!({"points":[[10,12],[13,15]]});
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(points.clone()))
                .await
                .unwrap_err(),
            StatusCode::FORBIDDEN
        );
        s.lock().unwrap().snapshot = json!({"edit":true});
        for id in 1..=16 {
            let reply = api(State(s.clone()), h.clone(), Json(points.clone()))
                .await
                .unwrap();
            assert_eq!(reply.0["queued"], id);
        }
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(points))
                .await
                .unwrap_err(),
            StatusCode::TOO_MANY_REQUESTS
        );
        assert!(
            api(State(s.clone()), h.clone(), Json(json!({"close":true})))
                .await
                .is_ok()
        );
        assert!(s.lock().unwrap().queue.is_empty());
        assert_eq!(
            api(State(s), h, Json(json!({}))).await.unwrap_err(),
            StatusCode::GONE
        );
    }
    #[tokio::test]
    async fn expired_code_is_rejected() {
        let (s, h) = fixture();
        s.lock().unwrap().expires = Instant::now();
        assert_eq!(
            api(State(s), h, Json(json!({"code":"example"})))
                .await
                .unwrap_err(),
            StatusCode::FORBIDDEN
        );
    }
}
