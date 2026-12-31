mod board;

use axum::{
    body::Body,
    extract::{DefaultBodyLimit, State},
    http::{HeaderMap, StatusCode},
    response::{Html, IntoResponse, Response},
    routing::{get, post},
    Json, Router,
};
use base64::{engine::general_purpose::URL_SAFE_NO_PAD as B64, Engine};
use board::{Board, Delta};
use rcgen::generate_simple_self_signed;
use rcgen::PublicKeyData;
use serde_json::{json, Map, Value};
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
    io::{AsyncRead, AsyncReadExt, AsyncWrite, AsyncWriteExt},
    net::{TcpListener, TcpStream},
    task::JoinSet,
    time::timeout,
};
use tokio_rustls::{
    rustls::{
        pki_types::{CertificateDer, PrivatePkcs8KeyDer},
        ServerConfig,
    },
    server::TlsStream,
    TlsAcceptor,
};

const WEB: &str = "127.0.0.1:18765";
const ORIGIN: &str = "http://127.0.0.1:18765";
const LIMIT: usize = 65536;
const QUEUE: usize = 16;
const MAX_WIDTH: f64 = 120.0;
/// Texto del PC, en unidades UTF-16 como las cuenta Kotlin.
const MAX_TEXT: usize = 2000;
/// Handshakes in flight at once; extra connections are closed on accept.
const ATTEMPTS: usize = 4;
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
    board: Board,
    seq: u64,
    next: u64,
    queue: VecDeque<Value>,
    offline: bool,
    /// Píxeles de la ventana del navegador; la tablet pinta el fondo a esa medida.
    win: Option<[u64; 2]>,
}
impl Session {
    fn new(browser_code: String, token: String, expires: Instant) -> Self {
        Session {
            browser_code: Some(browser_code),
            token,
            expires,
            last_web: None,
            closed: false,
            board: Board::default(),
            seq: 0,
            next: 1,
            queue: VecDeque::new(),
            offline: false,
            win: None,
        }
    }

    // Solo el primer corte inicia el plazo de reconexión.
    fn disconnect(&mut self) -> bool {
        if self.offline {
            return false;
        }
        self.offline = true;
        self.board.disconnect();
        self.seq += 1;
        true
    }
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
/// 2 to 1.024 points `[x,y]` or `[x,y,p]`, `|x|,|y| ≤ 1e6`, `p` in 0..1.
fn valid(points: &Value) -> bool {
    points.as_array().is_some_and(|p| {
        (2..=1024).contains(&p.len())
            && p.iter().all(|v| {
                v.as_array().is_some_and(|a| {
                    (2..=3).contains(&a.len())
                        && a[..2]
                            .iter()
                            .all(|n| n.as_f64().is_some_and(|x| x.abs() <= 1_000_000.0))
                        && a.get(2)
                            .is_none_or(|n| n.as_f64().is_some_and(|p| (0.0..=1.0).contains(&p)))
                })
            })
    })
}
fn clean_text(req: &Value) -> Option<&str> {
    let text = req["text"].as_str()?.trim();
    (!text.is_empty() && text.encode_utf16().count() <= MAX_TEXT).then_some(text)
}
/// New LaTeX for the formula `formula`, as it was at version `base`.
fn fix_op(req: &Value) -> Option<Map<String, Value>> {
    let mut op = Map::new();
    op.insert("formula".into(), json!(req["formula"].as_u64()?));
    op.insert("base".into(), json!(req["base"].as_u64()?));
    op.insert("text".into(), json!(clean_text(req)?));
    Some(op)
}
/// A text push: 1 to 2000 UTF-16 units once trimmed, at `[x,y]` with `|x|,|y| ≤ 1e6`.
fn text_op(req: &Value) -> Option<Map<String, Value>> {
    let text = clean_text(req)?;
    let at = req["at"].as_array().filter(|a| {
        a.len() == 2 && a.iter().all(|n| n.as_f64().is_some_and(|x| x.abs() <= 1_000_000.0))
    })?;
    let mut op = Map::new();
    op.insert("text".into(), json!(text));
    op.insert("at".into(), json!(at));
    Some(op)
}
/// The optional pen of a browser push, checked and ready for the tablet's `op`.
fn pen(req: &Value) -> Option<Map<String, Value>> {
    let mut op = Map::new();
    if let Some(tool) = req.get("tool") {
        let tool = tool
            .as_str()
            .filter(|t| ["pen", "marker", "highlighter"].contains(t))?;
        op.insert("tool".into(), json!(tool));
    }
    if let Some(argb) = req.get("argb") {
        let argb = argb
            .as_i64()
            .filter(|n| (i64::from(i32::MIN)..=i64::from(u32::MAX)).contains(n))?;
        // Kotlin's colour is a signed Int: 0xFFFF0000 and -65536 are the same red.
        op.insert("argb".into(), json!(argb as i32));
    }
    if let Some(width) = req.get("width") {
        let width = width.as_f64().filter(|w| *w > 0.0 && *w <= MAX_WIDTH)?;
        op.insert("width".into(), json!(width));
    }
    Some(op)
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
    if let Some(win) = req.get("win").and_then(Value::as_array) {
        if let [w, h] = win.as_slice() {
            let size = |v: &Value| v.as_u64().filter(|n| (64..=8192).contains(n));
            if let (Some(w), Some(h)) = (size(w), size(h)) {
                s.win = Some([w, h]);
            }
        }
    }
    if req["close"] == true {
        s.closed = true;
        s.queue.clear();
        s.board = Board::default();
        return Ok(Json(json!({"closed":true})));
    }
    if let Some(id) = req.get("bg") {
        let id = id.as_u64().ok_or(StatusCode::BAD_REQUEST)?;
        let picture = s.board.picture(id).ok_or(StatusCode::NOT_FOUND)?;
        return Ok(Json(json!({"id":id,"t":picture.kind,"data":picture.data})));
    }
    // A pointer-up already sent by the browser may race the first offline poll.
    if s.offline && req.get("points").is_none() && req.get("text").is_none() {
        return Ok(Json(json!({"seq":s.seq,"offline":true})));
    }
    if req.get("points").is_some() || req.get("text").is_some() {
        if !s.board.edit {
            return Err(StatusCode::FORBIDDEN);
        }
        let mut op = match req.get("points") {
            Some(points) if valid(points) => {
                let mut op = pen(&req).ok_or(StatusCode::BAD_REQUEST)?;
                op.insert("points".into(), points.clone());
                op
            }
            Some(_) => return Err(StatusCode::BAD_REQUEST),
            None if req.get("formula").is_some() => {
                if s.board.formulas.is_none() {
                    return Err(StatusCode::BAD_REQUEST);
                }
                fix_op(&req).ok_or(StatusCode::BAD_REQUEST)?
            }
            None => {
                let mut op = text_op(&req).ok_or(StatusCode::BAD_REQUEST)?;
                if req["math"] == true {
                    // Una tablet que no las conoce pondría el LaTeX como texto suelto.
                    if !s.board.math {
                        return Err(StatusCode::BAD_REQUEST);
                    }
                    op.insert("math".into(), json!(true));
                }
                op
            }
        };
        // A full queue drops this stroke only; the session stays open.
        if s.queue.len() >= QUEUE {
            return Err(StatusCode::TOO_MANY_REQUESTS);
        }
        let id = s.next;
        s.next += 1;
        op.insert("id".into(), json!(id));
        s.queue.push_back(Value::Object(op));
        return Ok(Json(json!({"queued":id})));
    }
    Ok(Json(if req["seq"] == s.seq {
        json!({"seq":s.seq})
    } else {
        json!({"seq":s.seq,"board":s.board.view()})
    }))
}
fn handshake(msg: &Value, key: &str, expires: Instant) -> bool {
    msg["v"] == 2 && msg["pair"] == key && Instant::now() < expires
}
fn reply(op: Value) -> Value {
    json!({"v":2,"op":op})
}
/// Applies one paired tablet message to the board. `{}` changes nothing; every change bumps `seq`.
fn receive(state: &Shared, msg: &Value) -> io::Result<()> {
    if let Some(delta) = Delta::parse(msg).map_err(io::Error::other)? {
        let mut s = state.lock().unwrap();
        if delta.reset {
            s.offline = false;
        }
        s.board.apply(delta);
        let accepted = s.board.accepted;
        while s
            .queue
            .front()
            .is_some_and(|op| op["id"].as_u64().is_some_and(|id| id <= accepted))
        {
            s.queue.pop_front();
        }
        s.seq += 1;
    }
    Ok(())
}
async fn read_frame<S: AsyncRead + Unpin>(stream: &mut S) -> io::Result<Value> {
    timeout(Duration::from_secs(6), async {
        let size = stream.read_u32().await? as usize;
        if !(1..=LIMIT).contains(&size) {
            return Err(io::Error::other("tamaño inválido"));
        }
        let mut data = vec![0; size];
        stream.read_exact(&mut data).await?;
        serde_json::from_slice::<Value>(&data).map_err(|_| io::Error::other("JSON inválido"))
    })
    .await?
}
async fn write_frame<S: AsyncWrite + Unpin>(stream: &mut S, msg: &Value) -> io::Result<()> {
    let data = serde_json::to_vec(msg)?;
    timeout(Duration::from_secs(6), async {
        stream.write_u32(data.len() as u32).await?;
        stream.write_all(&data).await?;
        stream.flush().await
    })
    .await?
}
type Tablet = TlsStream<TcpStream>;
/// TLS and the pairing frame of one connection. Touches no session state, so a probe that
/// connects and closes leaves the browser code, the key and the board as they were.
async fn pair(
    tcp: TcpStream,
    tls: TlsAcceptor,
    key: Arc<str>,
    expires: Instant,
) -> io::Result<Tablet> {
    tcp.set_nodelay(true)?;
    let mut stream = timeout(Duration::from_secs(6), tls.accept(tcp)).await??;
    if !handshake(&read_frame(&mut stream).await?, &key, expires) {
        return Err(io::Error::other("autorización rechazada"));
    }
    Ok(stream)
}
/// The paired session: answer, then one tablet frame per reply until either side ends it.
async fn session(mut stream: Tablet, state: Shared) -> io::Result<()> {
    loop {
        let ended = {
            let s = state.lock().unwrap();
            s.closed
                || s.last_web.map_or_else(
                    || Instant::now() >= s.expires,
                    |at| at.elapsed() > Duration::from_secs(6),
                )
        };
        if ended {
            // The tablet closes at once instead of retrying for 30 s; it may already be gone.
            let _ = write_frame(&mut stream, &json!({"v":2,"close":true})).await;
            return Ok(());
        }
        let (op, win) = {
            let s = state.lock().unwrap();
            // Only a tablet acknowledgment retires an operation, including across USB loss.
            let op = if s.offline {
                json!({})
            } else {
                s.queue.front().cloned().unwrap_or(json!({}))
            };
            (op, s.win)
        };
        let mut answer = reply(op);
        if let Some(win) = win {
            answer["win"] = json!(win);
        }
        write_frame(&mut stream, &answer).await?;
        let msg = read_frame(&mut stream).await?;
        if msg == json!({"v":2,"close":true}) {
            return Ok(());
        }
        receive(&state, &msg)?;
    }
}
/// Keeps accepting: failed probes and handshakes drop only their connection. At most one
/// paired session runs. A broken transport can resume with the same key for 32 seconds.
async fn tablet(
    listener: TcpListener,
    tls: TlsAcceptor,
    key: String,
    state: Shared,
) -> io::Result<()> {
    let key: Arc<str> = key.into();
    let mut expires = state.lock().unwrap().expires;
    let mut deadline = tokio::time::Instant::from_std(expires);
    let mut attempts: JoinSet<io::Result<Tablet>> = JoinSet::new();
    let mut paired: JoinSet<io::Result<()>> = JoinSet::new();
    loop {
        tokio::select! {
            accepted = listener.accept() => {
                let Ok((tcp, _)) = accepted else { continue };
                if attempts.len() < ATTEMPTS {
                    attempts.spawn(pair(tcp, tls.clone(), key.clone(), expires));
                }
            }
            Some(done) = attempts.join_next() => {
                if let Ok(Ok(stream)) = done {
                    if paired.is_empty() && !state.lock().unwrap().closed {
                        paired.spawn(session(stream, state.clone()));
                    }
                }
            }
            Some(end) = paired.join_next() => {
                match end.map_err(io::Error::other)? {
                    Ok(()) => return Ok(()),
                    Err(error) if matches!(error.kind(), io::ErrorKind::UnexpectedEof | io::ErrorKind::ConnectionReset |
                        io::ErrorKind::ConnectionAborted | io::ErrorKind::BrokenPipe | io::ErrorKind::TimedOut) => {
                        let mut s = state.lock().unwrap();
                        if s.closed { return Ok(()); }
                        if s.disconnect() {
                            expires = Instant::now() + Duration::from_secs(32);
                            deadline = tokio::time::Instant::from_std(expires);
                        }
                    }
                    Err(error) => return Err(error),
                }
            }
            _ = tokio::time::sleep_until(deadline), if paired.is_empty() => {
                return Err(io::Error::other("clave caducada"));
            }
        }
    }
}
/// A fresh self-signed identity: the acceptor, the pin the tablet checks and the certificate.
type Identity = (TlsAcceptor, String, CertificateDer<'static>);
fn identity() -> Result<Identity, Box<dyn std::error::Error>> {
    let cert = generate_simple_self_signed(vec!["localhost".to_string()])?;
    let pin = B64.encode(Sha256::digest(cert.signing_key.subject_public_key_info()));
    let private = PrivatePkcs8KeyDer::from(cert.signing_key.serialize_der());
    let der = cert.cert.der().clone();
    let config = ServerConfig::builder_with_provider(
        tokio_rustls::rustls::crypto::aws_lc_rs::default_provider().into(),
    )
    .with_safe_default_protocol_versions()?
    .with_no_client_auth()
    .with_single_cert(vec![der.clone()], private.into())?;
    Ok((TlsAcceptor::from(Arc::new(config)), pin, der))
}
#[tokio::main(flavor = "current_thread")]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    let web = TcpListener::bind(WEB).await?;
    let usb = TcpListener::bind("127.0.0.1:8766").await?;
    let (tls, pin, _) = identity()?;
    let pair = secret()?;
    let browser = secret()?;
    let shared = Arc::new(Mutex::new(Session::new(
        browser.clone(),
        secret()?,
        Instant::now() + Duration::from_secs(180),
    )));
    let router=Router::new().route("/",get(home)).route("/app.js",get(script)).route("/api",post(api))
        .layer(DefaultBodyLimit::max(LIMIT))
        .layer(axum::middleware::map_response(|mut r:Response<Body>|async move{
            let h=r.headers_mut();
            h.insert("content-security-policy","default-src 'none'; script-src 'self'; connect-src 'self'; img-src data:; style-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'".parse().unwrap());
            h.insert("cache-control","no-store".parse().unwrap());
            h.insert("x-content-type-options","nosniff".parse().unwrap());
            r
        })).with_state(shared.clone());
    if std::env::args().nth(1).as_deref() == Some("--auto") {
        // Only the local launcher receives the single-use keys, never a terminal or a log file.
        use std::os::unix::fs::FileTypeExt;
        if !std::fs::metadata("/proc/self/fd/1")?.file_type().is_fifo() {
            return Err("Dual requires a private pipe".into());
        }
        writeln!(io::stdout(), "{pin}.{pair} {browser}")?;
    } else {
        let mut tty = File::options().write(true).open("/dev/tty")?;
        writeln!(tty,"AtlasNotes Dual · {ORIGIN}\nTablet  {pin}.{pair}\nWeb     {browser}\nCaduca en 3 minutos. Ctrl+C para cerrar.")?;
    }
    tokio::select! {
        result=axum::serve(web,router).into_future()=>result?,
        result=tablet(usb,tls,pair,shared)=>result?,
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
        assert!(valid(&json!([[1, 2, 0.5], [3, 4]])));
        assert!(!valid(&json!([[1, 2, 1.5], [3, 4]])));
        assert!(!valid(&json!([[1, 2, 0.5, 9], [3, 4]])));
    }
}

#[cfg(test)]
mod session_tests {
    use super::*;
    fn fixture() -> (Shared, HeaderMap) {
        let session = Arc::new(Mutex::new(Session::new(
            "example".to_string(),
            "test-session".to_string(),
            Instant::now() + Duration::from_secs(30),
        )));
        let mut headers = HeaderMap::new();
        headers.insert("host", WEB.parse().unwrap());
        headers.insert("origin", ORIGIN.parse().unwrap());
        (session, headers)
    }
    async fn login(s: &Shared, h: &mut HeaderMap) {
        let reply = api(State(s.clone()), h.clone(), Json(json!({"code":"example"})))
            .await
            .unwrap();
        assert_eq!(reply.0["token"], "test-session");
        h.insert("authorization", "test-session".parse().unwrap());
    }
    async fn poll(s: &Shared, h: &HeaderMap, seq: i64) -> Value {
        api(State(s.clone()), h.clone(), Json(json!({ "seq": seq })))
            .await
            .unwrap()
            .0
    }
    #[tokio::test]
    async fn usb_resume_retains_only_unacknowledged_ink_and_respects_read_only() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        let pen = json!({"points":[[1,2],[3,4]]});
        assert!(s.lock().unwrap().disconnect());
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(pen.clone()))
                .await
                .unwrap_err(),
            StatusCode::FORBIDDEN
        );
        receive(
            &s,
            &json!({"v":2,"reset":true,"edit":true,"add":[[1,0,1,[1,2]]]}),
        )
        .unwrap();
        {
            let mut session = s.lock().unwrap();
            assert!(session.disconnect());
            assert!(session.board.view().is_null());
            let seq = session.seq;
            assert!(!session.disconnect());
            assert_eq!(session.seq, seq);
        }
        for id in 1..=2 {
            let result = api(State(s.clone()), h.clone(), Json(pen.clone()))
                .await
                .unwrap();
            assert_eq!(result.0["queued"], id);
        }
        let hidden = poll(&s, &h, -1).await;
        assert_eq!(hidden["offline"], true);
        assert!(hidden.get("board").is_none());
        receive(&s, &json!({"v":2,"reset":true,"accepted":1,"edit":true})).unwrap();
        assert_eq!(s.lock().unwrap().queue.front().unwrap()["id"], 2);
        receive(&s, &json!({"v":2,"accepted":2})).unwrap();
        assert!(s.lock().unwrap().queue.is_empty());
        assert_eq!(poll(&s, &h, -1).await["board"]["ink"], json!([]));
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
        receive(&s, &json!({"v":2,"edit":true,"accepted":0})).unwrap();
        for id in 1..=16 {
            let reply = api(State(s.clone()), h.clone(), Json(points.clone()))
                .await
                .unwrap();
            assert_eq!(reply.0["queued"], id);
        }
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
    #[test]
    fn handshake_and_replies_are_v2() {
        let later = Instant::now() + Duration::from_secs(30);
        assert!(handshake(&json!({"v":2,"pair":"k"}), "k", later));
        assert!(!handshake(&json!({"v":1,"pair":"k"}), "k", later));
        assert!(!handshake(&json!({"v":2,"pair":"x"}), "k", later));
        assert!(!handshake(&json!({"v":2,"pair":"k"}), "k", Instant::now()));
        assert_eq!(reply(json!({})), json!({"v":2,"op":{}}));
        assert_eq!(reply(json!({"id":1})), json!({"v":2,"op":{"id":1}}));
    }
    #[tokio::test]
    async fn board_is_waiting_until_the_tablet_speaks_and_empty_is_ignored() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        assert_eq!(poll(&s, &h, -1).await, json!({"seq":0,"board":null}));
        receive(&s, &json!({})).unwrap();
        assert_eq!(poll(&s, &h, 0).await, json!({"seq":0}));
    }
    #[tokio::test]
    async fn accumulates_add_delete_order_and_reset_in_v1_shape() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        receive(
            &s,
            &json!({"v":2,"add":[[1,-16777216,3.0,[0,0,10,10]],[2,-65536,5.5,[1,2,3,4]]],
                    "order":[1,2],"reset":true,"edit":false,"accepted":0}),
        )
        .unwrap();
        assert_eq!(
            poll(&s, &h, 0).await,
            json!({"seq":1,"board":{"v":1,"ink":[[-16777216,3.0,[0.0,0.0,10.0,10.0]],
                [-65536,5.5,[1.0,2.0,3.0,4.0]]],"edit":false,"accepted":0}})
        );
        assert_eq!(poll(&s, &h, 1).await, json!({"seq":1}));
        // Reorder.
        receive(&s, &json!({"v":2,"order":[2,1]})).unwrap();
        let next = poll(&s, &h, 1).await;
        assert_eq!(next["seq"], 2);
        assert_eq!(next["board"]["ink"][0][0], -65536);
        assert_eq!(next["board"]["ink"][1][0], -16777216);
        // Add without an order goes on top; delete drops it from ink and order.
        receive(&s, &json!({"v":2,"add":[[3,255,1.0,[5,5,6,6]]]})).unwrap();
        receive(&s, &json!({"v":2,"del":[2],"edit":true,"accepted":4})).unwrap();
        let next = poll(&s, &h, 2).await;
        assert_eq!(next["seq"], 4);
        assert_eq!(
            next["board"],
            json!({"v":1,"ink":[[-16777216,3.0,[0.0,0.0,10.0,10.0]],[255,1.0,[5.0,5.0,6.0,6.0]]],
                "edit":true,"accepted":4})
        );
        // Reset empties the board but keeps edit and accepted.
        receive(&s, &json!({"v":2,"reset":true})).unwrap();
        assert_eq!(
            poll(&s, &h, 4).await,
            json!({"seq":5,"board":{"v":1,"ink":[],"edit":true,"accepted":4}})
        );
    }
    #[tokio::test]
    async fn page_reset_is_atomic_and_canvas_clears_page_size() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        receive(
            &s,
            &json!({"v":2,"reset":true,"page":[600,800],"add":[[1,0,1,[1,2]]]}),
        )
        .unwrap();
        let before = poll(&s, &h, -1).await;
        assert_eq!(before["board"]["page"], json!([600.0, 800.0]));
        for size in [json!([0, 800]), json!([1]), json!([600, "x"]), json!(null)] {
            assert!(receive(&s, &json!({"v":2,"reset":true,"page":size})).is_err());
            assert_eq!(poll(&s, &h, -1).await, before);
        }
        assert!(receive(&s, &json!({"v":2,"page":[1,2]})).is_err());
        receive(&s, &json!({"v":2,"edit":true})).unwrap();
        assert_eq!(
            poll(&s, &h, -1).await["board"]["page"],
            before["board"]["page"]
        );
        receive(&s, &json!({"v":2,"reset":true})).unwrap();
        let canvas = poll(&s, &h, -1).await;
        assert!(canvas["board"].get("page").is_none());
        assert_eq!(canvas["board"]["ink"], json!([]));
    }
    #[tokio::test]
    async fn malformed_tablet_messages_change_nothing() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        receive(&s, &json!({"v":2,"add":[[1,0,1.0,[0,0,1,1]]],"edit":true})).unwrap();
        for bad in [
            json!({"v":1,"add":[[2,0,1.0,[0,0,1,1]]]}),
            json!({"v":2,"add":[[2,0,1.0,[0,0,1]]]}),
            json!({"v":2,"add":[[2,0,1.0,[0,"x",1,1]]]}),
            json!({"v":2,"add":[[2,0,1.0,[0,0,1,1]]],"del":["a"]}),
            json!({"v":2,"order":[1.5]}),
            json!({"v":2,"edit":"yes"}),
            json!({"v":2,"reset":1}),
        ] {
            assert!(receive(&s, &bad).is_err(), "{bad}");
        }
        let now = poll(&s, &h, 0).await;
        assert_eq!(now["seq"], 1);
        assert_eq!(now["board"]["ink"], json!([[0, 1.0, [0.0, 0.0, 1.0, 1.0]]]));
    }
    #[tokio::test]
    async fn pen_properties_reach_the_tablet() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        receive(&s, &json!({"v":2,"edit":true,"accepted":0})).unwrap();
        let push =
            json!({"points":[[1,2],[3,4,0.5]],"tool":"marker","argb":4294901760u32,"width":7.5});
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(push))
                .await
                .unwrap()
                .0,
            json!({"queued":1})
        );
        let old = json!({"points":[[1,2],[3,4]]});
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(old)).await.unwrap().0,
            json!({"queued":2})
        );
        for bad in [
            json!({"points":[[1,2],[3,4]],"tool":"eraser"}),
            json!({"points":[[1,2],[3,4]],"argb":"red"}),
            json!({"points":[[1,2],[3,4]],"argb":4294967296u64}),
            json!({"points":[[1,2],[3,4]],"width":0}),
            json!({"points":[[1,2],[3,4]],"width":121}),
            json!({"points":[[1,2],[3,4,1.5]]}),
        ] {
            assert_eq!(
                api(State(s.clone()), h.clone(), Json(bad.clone()))
                    .await
                    .unwrap_err(),
                StatusCode::BAD_REQUEST,
                "{bad}"
            );
        }
        let mut q = s.lock().unwrap();
        assert_eq!(
            q.queue.pop_front().unwrap(),
            json!({"id":1,"tool":"marker","argb":-65536,"width":7.5,"points":[[1,2],[3,4,0.5]]})
        );
        assert_eq!(
            q.queue.pop_front().unwrap(),
            json!({"id":2,"points":[[1,2],[3,4]]})
        );
        assert!(q.queue.is_empty());
    }
    #[tokio::test]
    async fn text_from_the_pc_shares_the_queue() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        receive(&s, &json!({"v":2,"edit":false,"accepted":0})).unwrap();
        let hello = json!({"text":" hola ","at":[10.5,20]});
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(hello.clone())).await.unwrap_err(),
            StatusCode::FORBIDDEN
        );
        receive(&s, &json!({"v":2,"edit":true})).unwrap();
        assert_eq!(api(State(s.clone()), h.clone(), Json(hello)).await.unwrap().0, json!({"queued":1}));
        let stroke = json!({"points":[[1,2],[3,4]]});
        assert_eq!(api(State(s.clone()), h.clone(), Json(stroke)).await.unwrap().0, json!({"queued":2}));
        let long = "ñ".repeat(MAX_TEXT);
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(json!({"text":long,"at":[0,0]}))).await.unwrap().0,
            json!({"queued":3})
        );
        for bad in [
            json!({"text":"   ","at":[0,0]}),
            json!({"text":"a".repeat(MAX_TEXT + 1),"at":[0,0]}),
            // Un emoji son dos unidades UTF-16, como en Kotlin.
            json!({"text":"😀".repeat(MAX_TEXT / 2 + 1),"at":[0,0]}),
            json!({"text":"a","at":[0]}),
            json!({"text":"a","at":[0,2e6]}),
            json!({"text":"a","at":["0",0]}),
            json!({"text":"a"}),
            json!({"text":7,"at":[0,0]}),
        ] {
            assert_eq!(
                api(State(s.clone()), h.clone(), Json(bad.clone())).await.unwrap_err(),
                StatusCode::BAD_REQUEST,
                "{bad}"
            );
        }
        let q = s.lock().unwrap();
        assert_eq!(q.queue[0], json!({"id":1,"text":"hola","at":[10.5,20]}));
        assert_eq!(q.queue[1]["id"], 2);
        assert_eq!(q.queue.len(), 3);
    }
    #[tokio::test]
    async fn a_formula_from_the_pc_needs_a_tablet_that_knows_them() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        let formula = json!({"text":"\\frac{a}{b}","at":[1,2],"math":true});
        receive(&s, &json!({"v":2,"edit":true,"accepted":0,"view":[0,0,60,40]})).unwrap();
        assert!(s.lock().unwrap().board.view().get("math").is_none(), "una APK antigua no lo dice");
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(formula.clone())).await.unwrap_err(),
            StatusCode::BAD_REQUEST
        );
        receive(&s, &json!({"v":2,"math":true})).unwrap();
        assert_eq!(s.lock().unwrap().board.view()["math"], true);
        assert_eq!(api(State(s.clone()), h.clone(), Json(formula)).await.unwrap().0, json!({"queued":1}));
        assert_eq!(api(State(s.clone()), h.clone(), Json(json!({"text":"a","at":[1,2]}))).await.unwrap().0, json!({"queued":2}));
        let mut q = s.lock().unwrap();
        assert_eq!(q.queue[0], json!({"id":1,"text":"\\frac{a}{b}","at":[1,2],"math":true}));
        assert!(q.queue[1].get("math").is_none());
        q.board.disconnect();
        assert!(q.board.math, "la misma app vuelve tras el corte: lo escrito mientras tanto espera");
    }
    #[tokio::test]
    async fn a_formula_is_corrected_against_the_version_the_pc_saw() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        let fix = json!({"formula":7,"base":2,"text":" x^3 "});
        receive(&s, &json!({"v":2,"edit":true,"accepted":0,"math":true})).unwrap();
        assert!(s.lock().unwrap().board.view().get("formulas").is_none(), "una APK antigua no las manda");
        assert_eq!(api(State(s.clone()), h.clone(), Json(fix.clone())).await.unwrap_err(), StatusCode::BAD_REQUEST);
        let good = json!([7, 2, 0, 0, 60, 20, "x^2"]);
        receive(&s, &json!({"v":2,"formulas":[good, [8, 1, 0, 0, 0, 0, "sin sitio"], [9, 1], 4]})).unwrap();
        assert_eq!(s.lock().unwrap().board.view()["formulas"], json!([good]));
        receive(&s, &json!({"v":2,"edit":false})).unwrap();
        assert_eq!(api(State(s.clone()), h.clone(), Json(fix.clone())).await.unwrap_err(), StatusCode::FORBIDDEN);
        receive(&s, &json!({"v":2,"edit":true})).unwrap();
        assert_eq!(api(State(s.clone()), h.clone(), Json(fix.clone())).await.unwrap().0, json!({"queued":1}));
        for bad in [
            json!({"formula":-1,"base":2,"text":"x"}),
            json!({"formula":7,"text":"x"}),
            json!({"formula":7,"base":2,"text":"  "}),
        ] {
            assert_eq!(api(State(s.clone()), h.clone(), Json(bad)).await.unwrap_err(), StatusCode::BAD_REQUEST);
        }
        assert_eq!(s.lock().unwrap().queue[0], json!({"id":1,"formula":7,"base":2,"text":"x^3"}));
        s.lock().unwrap().board.disconnect();
        assert_eq!(api(State(s.clone()), h.clone(), Json(fix)).await.unwrap().0, json!({"queued":2}));
        receive(&s, &json!({"v":2,"refused":[[1,"changed",3,"y"],["x"],[2,"gone",1]],"accepted":1})).unwrap();
        let s = s.lock().unwrap();
        assert_eq!(s.board.view()["refused"], json!([[1, "changed", 3, "y"]]));
        assert_eq!(s.queue.len(), 1);
    }
    #[tokio::test]
    async fn full_queue_refuses_without_ending_the_session() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        receive(&s, &json!({"v":2,"edit":true,"accepted":0})).unwrap();
        let points = json!({"points":[[10,12],[13,15]]});
        for id in 1..=16 {
            let reply = api(State(s.clone()), h.clone(), Json(points.clone()))
                .await
                .unwrap();
            assert_eq!(reply.0["queued"], id);
        }
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(points.clone()))
                .await
                .unwrap_err(),
            StatusCode::TOO_MANY_REQUESTS
        );
        assert!(!s.lock().unwrap().closed);
        assert_eq!(poll(&s, &h, 1).await, json!({"seq":1}));
        assert_eq!(s.lock().unwrap().queue.pop_front().unwrap()["id"], 1);
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(points))
                .await
                .unwrap()
                .0,
            json!({"queued":17})
        );
    }
    async fn connect(
        addr: std::net::SocketAddr,
        der: &CertificateDer<'static>,
    ) -> tokio_rustls::client::TlsStream<TcpStream> {
        use tokio_rustls::rustls::{pki_types::ServerName, ClientConfig, RootCertStore};
        let mut roots = RootCertStore::empty();
        roots.add(der.clone()).unwrap();
        let config = ClientConfig::builder_with_provider(
            tokio_rustls::rustls::crypto::aws_lc_rs::default_provider().into(),
        )
        .with_safe_default_protocol_versions()
        .unwrap()
        .with_root_certificates(roots)
        .with_no_client_auth();
        tokio_rustls::TlsConnector::from(Arc::new(config))
            .connect(
                ServerName::try_from("localhost").unwrap(),
                TcpStream::connect(addr).await.unwrap(),
            )
            .await
            .unwrap()
    }
    #[tokio::test]
    async fn probes_and_second_pairs_do_not_end_the_helper() {
        let (s, _) = fixture();
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let (tls, _, der) = identity().unwrap();
        let helper = tokio::spawn(tablet(listener, tls, "k".into(), s.clone()));
        let hello = json!({"v":2,"pair":"k"});
        // A bare TCP probe and a wrong key drop only their own connection.
        drop(TcpStream::connect(addr).await.unwrap());
        let mut wrong = connect(addr, &der).await;
        write_frame(&mut wrong, &json!({"v":2,"pair":"x"}))
            .await
            .unwrap();
        assert!(read_frame(&mut wrong).await.is_err());
        let mut old = connect(addr, &der).await;
        write_frame(&mut old, &json!({"v":1,"pair":"k"}))
            .await
            .unwrap();
        assert!(read_frame(&mut old).await.is_err());
        let mut good = connect(addr, &der).await;
        write_frame(&mut good, &hello).await.unwrap();
        assert_eq!(read_frame(&mut good).await.unwrap(), json!({"v":2,"op":{}}));
        // While paired, probes are still served and a second pair is closed.
        drop(TcpStream::connect(addr).await.unwrap());
        let mut second = connect(addr, &der).await;
        write_frame(&mut second, &hello).await.unwrap();
        assert!(read_frame(&mut second).await.is_err());
        assert!(!helper.is_finished());
        {
            let state = s.lock().unwrap();
            assert_eq!(state.browser_code.as_deref(), Some("example"));
            assert!(state.expires > Instant::now());
            assert_eq!(state.seq, 0);
        }
        write_frame(
            &mut good,
            &json!({"v":2,"add":[[1,0,1.0,[0,0,1,1]]],"del":[]}),
        )
        .await
        .unwrap();
        assert_eq!(read_frame(&mut good).await.unwrap(), json!({"v":2,"op":{}}));
        assert_eq!(s.lock().unwrap().seq, 1);
        s.lock().unwrap().closed = true;
        write_frame(&mut good, &json!({})).await.unwrap();
        // «Desconectar» en el PC también cierra la tablet, sin reintentos.
        assert_eq!(read_frame(&mut good).await.unwrap(), json!({"v":2,"close":true}));
        helper.await.unwrap().unwrap();
    }
    #[tokio::test]
    async fn view_and_background_in_parts() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        receive(&s, &json!({"v":2,"reset":true,"edit":false,"add":[]})).unwrap();
        receive(&s, &json!({"v":2,"view":[0,10,300,410],"pdf":true})).unwrap();
        let rect = json!([-10, 0, 310, 420]);
        receive(&s, &json!({"v":2,"bg":{"id":1,"i":1,"n":2,"rect":rect,"d":"REVG"}})).unwrap();
        let mid = poll(&s, &h, -1).await;
        assert_eq!(mid["board"]["view"], json!([0.0, 10.0, 300.0, 410.0]));
        assert!(mid["board"].get("bg").is_none());
        assert_eq!(mid["board"]["loading"], json!([1, 2]));
        assert_eq!(mid["board"]["pdf"], true);
        receive(&s, &json!({"v":2,"bg":{"id":1,"i":0,"n":2,"rect":rect,"d":"QUJD"}})).unwrap();
        let done = poll(&s, &h, -1).await;
        assert_eq!(done["board"]["bg"]["id"], 1);
        assert!(done["board"].get("loading").is_none());
        let pic = api(State(s.clone()), h.clone(), Json(json!({"bg":1}))).await.unwrap().0;
        assert_eq!(pic["data"], "QUJDREVG");
        assert_eq!(
            api(State(s.clone()), h.clone(), Json(json!({"bg":2}))).await.unwrap_err(),
            StatusCode::NOT_FOUND
        );
        for bad in [
            json!({"v":2,"view":[0,0,0,10]}),
            json!({"v":2,"bg":{"id":2,"i":2,"n":2,"rect":rect,"d":"QQ=="}}),
            json!({"v":2,"bg":{"id":2,"i":0,"n":1,"rect":rect,"d":"<script>"}}),
        ] {
            assert!(receive(&s, &bad).is_err(), "{bad}");
        }
        // Hasta 16 zonas: la nueva tapa entera la vieja y la sustituye; una al lado se suma.
        let wide = json!([-20, -10, 320, 430]);
        receive(&s, &json!({"v":2,"bg":{"id":3,"i":0,"n":1,"rect":wide,"t":"webp","g":0,"d":"QQ=="}})).unwrap();
        let side = json!([400, 0, 700, 400]);
        receive(&s, &json!({"v":2,"bg":{"id":4,"i":0,"n":1,"rect":side,"d":"Qg=="}})).unwrap();
        let both = poll(&s, &h, -1).await;
        assert_eq!(both["board"]["bgs"].as_array().unwrap().iter().map(|b| b["id"].as_u64().unwrap()).collect::<Vec<_>>(), [3, 4]);
        assert_eq!(both["board"]["bgs"][0]["t"], "webp");
        assert_eq!(both["board"]["bg"]["id"], 4);
        let webp = api(State(s.clone()), h.clone(), Json(json!({"bg":3}))).await.unwrap().0;
        assert_eq!((webp["t"].as_str(), webp["data"].as_str()), (Some("webp"), Some("QQ==")));
        // Otra generación (el fondo cambió en la tablet) deja solo la nueva.
        receive(&s, &json!({"v":2,"bg":{"id":5,"i":0,"n":1,"rect":rect,"g":7,"d":"Qw=="}})).unwrap();
        let fresh = poll(&s, &h, -1).await;
        assert_eq!(fresh["board"]["bgs"].as_array().unwrap().len(), 1);
        for i in 0..20u64 {
            let r = json!([i as f64 * 1000.0, 0, i as f64 * 1000.0 + 10.0, 10]);
            receive(&s, &json!({"v":2,"bg":{"id":10 + i,"i":0,"n":1,"rect":r,"g":7,"d":"RA=="}})).unwrap();
        }
        let many = poll(&s, &h, -1).await;
        let ids = many["board"]["bgs"].as_array().unwrap();
        assert_eq!((ids.len(), ids[0]["id"].as_u64(), ids[15]["id"].as_u64()), (16, Some(14), Some(29)));
        assert!(receive(&s, &json!({"v":2,"bg":{"id":40,"i":0,"n":1,"rect":rect,"t":"png","d":"QQ=="}})).is_err());
        let _ = api(State(s.clone()), h.clone(), Json(json!({"seq":0,"win":[1280,720]}))).await.unwrap();
        assert_eq!(s.lock().unwrap().win, Some([1280, 720]));
    }

    #[tokio::test]
    async fn the_document_kind_reaches_the_browser() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        receive(&s, &json!({"v":2,"reset":true,"view":[0,0,600,400]})).unwrap();
        let board = || async { poll(&s, &h, -1).await["board"].clone() };
        assert!(board().await.get("doc").is_none(), "una APK antigua no lo manda");
        for kind in ["note", "board"] {
            receive(&s, &json!({"v":2,"doc":kind})).unwrap();
            assert_eq!(board().await["doc"], kind);
        }
        receive(&s, &json!({"v":2,"doc":"otro","view":[0,0,60,40]})).unwrap();
        receive(&s, &json!({"v":2,"doc":7})).unwrap();
        assert_eq!(board().await["doc"], "board", "lo desconocido se ignora");
        s.lock().unwrap().disconnect();
        receive(&s, &json!({"v":2,"reset":true})).unwrap();
        assert!(board().await.get("doc").is_none(), "otra conexión empieza sin tipo");
    }
    #[tokio::test]
    async fn pdf_pages_are_kept_apart_from_views() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        receive(&s, &json!({"v":2,"reset":true,"edit":false,"add":[]})).unwrap();
        receive(&s, &json!({"v":2,"view":[0,0,600,400],"pdf":true,"pages":3})).unwrap();
        // Una vista nítida y la página 1, que la pisa: la vista vieja se va.
        let p1 = json!([0, 0, 600, 800]);
        receive(&s, &json!({"v":2,"bg":{"id":1,"i":0,"n":1,"rect":[0,0,600,400],"d":"QQ=="}})).unwrap();
        let start = poll(&s, &h, -1).await;
        assert_eq!(start["board"]["linking"], json!([0, 3]));
        receive(&s, &json!({"v":2,"bg":{"id":2,"i":0,"n":1,"rect":p1,"p":0,"t":"webp","d":"Qg=="}})).unwrap();
        let one = poll(&s, &h, -1).await;
        assert_eq!(one["board"]["pages"], json!([{"id":2,"rect":[0.0,0.0,600.0,800.0],"t":"webp"}]));
        assert!(one["board"].get("bgs").is_none());
        assert_eq!(one["board"]["linking"], json!([1, 3]));
        // Las demás páginas, desordenadas; una página nueva sustituye a la de su índice.
        let p3 = json!([0, 1640, 600, 2440]);
        receive(&s, &json!({"v":2,"bg":{"id":3,"i":0,"n":1,"rect":p3,"p":2,"d":"Qw=="}})).unwrap();
        let p2 = json!([0, 820, 600, 1620]);
        receive(&s, &json!({"v":2,"bg":{"id":4,"i":0,"n":1,"rect":p2,"p":1,"d":"RA=="}})).unwrap();
        receive(&s, &json!({"v":2,"bg":{"id":5,"i":0,"n":1,"rect":p2,"p":1,"d":"RQ=="}})).unwrap();
        let all = poll(&s, &h, -1).await;
        let ids: Vec<u64> = all["board"]["pages"].as_array().unwrap().iter().map(|p| p["id"].as_u64().unwrap()).collect();
        assert_eq!(ids, [2, 5, 3]);
        assert!(all["board"].get("linking").is_none());
        let pic = api(State(s.clone()), h.clone(), Json(json!({"bg":5}))).await.unwrap().0;
        assert_eq!(pic["data"], "RQ==");
        // Una vista nueva no toca las páginas; quitar una página en la tablet la olvida aquí.
        receive(&s, &json!({"v":2,"bg":{"id":6,"i":0,"n":1,"rect":[0,0,300,200],"g":9,"d":"Rg=="}})).unwrap();
        receive(&s, &json!({"v":2,"pages":2})).unwrap();
        let less = poll(&s, &h, -1).await;
        assert_eq!(less["board"]["pages"].as_array().unwrap().len(), 2);
        assert_eq!(less["board"]["bgs"][0]["id"], 6);
        for bad in [
            json!({"v":2,"pages":-1}),
            json!({"v":2,"pages":100001}),
            json!({"v":2,"bg":{"id":7,"i":0,"n":1,"rect":p1,"p":"0","d":"QQ=="}}),
            json!({"v":2,"bg":{"id":7,"i":0,"n":1,"rect":p1,"p":100000,"d":"QQ=="}}),
        ] {
            assert!(receive(&s, &bad).is_err(), "{bad}");
        }
    }
    #[tokio::test]
    async fn delete_runs_before_add_in_one_frame() {
        let (s, mut h) = fixture();
        login(&s, &mut h).await;
        receive(&s, &json!({"v":2,"add":[[1,0,1.0,[0,0,1,1]]],"del":[]})).unwrap();
        receive(
            &s,
            &json!({"v":2,"add":[[1,7,2.0,[2,2,3,3]]],"del":[1],"order":[1]}),
        )
        .unwrap();
        receive(&s, &json!({"v":2,"add":[],"del":[]})).unwrap();
        let now = poll(&s, &h, 0).await;
        assert_eq!(now["seq"], 2);
        assert_eq!(now["board"]["ink"], json!([[7, 2.0, [2.0, 2.0, 3.0, 3.0]]]));
    }
}
