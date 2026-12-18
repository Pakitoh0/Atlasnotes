//! Protocolo de laboratorio DUAL-MIDI-1. Cada paquete viaja en un SysEx
//! F0 7D <datos de 7 bits> F7. 7D es el identificador MIDI de uso no comercial.
//! Paquete sin codificar: tipo (1) · secuencia (2, BE) · datos · CRC-32 (4, BE).
//! Mayúsculas = PC. Minúsculas = tablet.
use std::{
    collections::VecDeque,
    io,
    time::{Duration, Instant},
};

pub const HELLO: &[u8] = b"DUAL-MIDI-1";
pub const MAX_PAYLOAD: usize = 1024;
const MAX_BODY: usize = 1 + (MAX_PAYLOAD + 7).div_ceil(7) * 8;

pub fn crc32(data: &[u8]) -> u32 {
    let mut c = !0u32;
    for &b in data {
        c ^= b as u32;
        for _ in 0..8 {
            c = if c & 1 != 0 { (c >> 1) ^ 0xEDB8_8320 } else { c >> 1 };
        }
    }
    !c
}

pub fn pack7(raw: &[u8]) -> Vec<u8> {
    let mut out = Vec::with_capacity(raw.len().div_ceil(7) * 8);
    for chunk in raw.chunks(7) {
        let mut high = 0u8;
        for (i, b) in chunk.iter().enumerate() {
            high |= (b >> 7) << i;
        }
        out.push(high);
        out.extend(chunk.iter().map(|b| b & 0x7f));
    }
    out
}

pub fn unpack7(data: &[u8]) -> Option<Vec<u8>> {
    let mut out = Vec::with_capacity(data.len() * 7 / 8);
    for group in data.chunks(8) {
        let (high, low) = (group[0], &group[1..]);
        if low.is_empty() || high >> low.len() != 0 || low.iter().any(|b| *b > 0x7f) {
            return None;
        }
        out.extend(low.iter().enumerate().map(|(i, b)| b | ((high >> i) & 1) << 7));
    }
    Some(out)
}

#[derive(Clone, Debug, PartialEq)]
pub struct Packet {
    pub kind: u8,
    pub seq: u16,
    pub payload: Vec<u8>,
}

impl Packet {
    pub fn new(kind: u8, seq: u16, payload: &[u8]) -> Self {
        Packet { kind, seq, payload: payload.to_vec() }
    }
    pub fn encode(&self) -> Vec<u8> {
        assert!(self.payload.len() <= MAX_PAYLOAD);
        let mut raw = vec![self.kind];
        raw.extend(self.seq.to_be_bytes());
        raw.extend(&self.payload);
        raw.extend(crc32(&raw).to_be_bytes());
        let mut wire = vec![0xF0, 0x7D];
        wire.extend(pack7(&raw));
        wire.push(0xF7);
        wire
    }
    fn decode(body: &[u8]) -> Result<Self, &'static str> {
        let raw = unpack7(body).ok_or("SysEx mal codificado")?;
        if raw.len() < 7 {
            return Err("Paquete MIDI demasiado corto");
        }
        let (data, sum) = raw.split_at(raw.len() - 4);
        if crc32(data).to_be_bytes() != sum {
            return Err("CRC incorrecto: datos MIDI dañados");
        }
        Ok(Packet { kind: data[0], seq: u16::from_be_bytes([data[1], data[2]]), payload: data[3..].to_vec() })
    }
}

/// Reconstruye SysEx aunque lleguen troceados en cualquier punto.
#[derive(Default)]
pub struct Parser {
    body: Vec<u8>,
    inside: bool,
    overflow: bool,
}

impl Parser {
    pub fn feed(&mut self, bytes: &[u8], out: &mut Vec<Result<Packet, &'static str>>) {
        for &b in bytes {
            match b {
                0xF0 => {
                    self.inside = true;
                    self.overflow = false;
                    self.body.clear();
                }
                0xF7 => {
                    if std::mem::take(&mut self.inside) {
                        if self.overflow {
                            out.push(Err("SysEx demasiado largo"));
                        } else if self.body.first() == Some(&0x7D) {
                            out.push(Packet::decode(&self.body[1..]));
                        }
                    }
                }
                0xF8.. => {} // tiempo real: puede intercalarse
                0x80.. => self.inside = false,
                _ if self.inside => {
                    if self.body.len() <= MAX_BODY {
                        self.body.push(b)
                    } else {
                        self.overflow = true
                    }
                }
                _ => {}
            }
        }
    }
}

pub trait Link {
    fn send(&mut self, wire: &[u8]) -> io::Result<()>;
    /// Devuelve bytes recibidos o TimedOut.
    fn recv(&mut self, timeout: Duration) -> io::Result<Vec<u8>>;
}

/// Tablet simulada con la misma lógica que MidiPeer en Kotlin.
#[derive(Default)]
pub struct Peer {
    pub heartbeats: u32,
    pub close_after: Option<u32>,
}
impl Peer {
    pub fn handle(&mut self, p: &Packet) -> Option<Packet> {
        match p.kind {
            b'S' => Some(Packet::new(b'l', p.seq, HELLO)),
            b'D' => Some(Packet::new(b'd', p.seq, &p.payload)),
            b'H' => {
                self.heartbeats += 1;
                let done = self.close_after.is_some_and(|n| self.heartbeats >= n);
                Some(Packet::new(if done { b'c' } else { b'h' }, p.seq, &[]))
            }
            _ => None,
        }
    }
}

pub struct Wire<L: Link> {
    pub link: L,
    parser: Parser,
    ready: VecDeque<Packet>,
    /// Simulación en bucle: el mismo puerto devuelve lo que enviamos.
    pub sim: Option<Peer>,
}

impl<L: Link> Wire<L> {
    pub fn new(link: L, sim: Option<Peer>) -> Self {
        Wire { link, parser: Parser::default(), ready: VecDeque::new(), sim }
    }
    pub fn send(&mut self, p: &Packet) -> io::Result<()> {
        self.link.send(&p.encode())
    }
    pub fn next(&mut self, timeout: Duration) -> io::Result<Packet> {
        let deadline = Instant::now() + timeout;
        loop {
            if let Some(p) = self.ready.pop_front() {
                return Ok(p);
            }
            let left = deadline.saturating_duration_since(Instant::now());
            if left.is_zero() {
                return Err(io::ErrorKind::TimedOut.into());
            }
            let bytes = self.link.recv(left)?;
            let mut found = Vec::new();
            self.parser.feed(&bytes, &mut found);
            for item in found {
                let p = item.map_err(io::Error::other)?;
                if p.kind.is_ascii_uppercase() {
                    match self.sim.as_mut() {
                        Some(peer) => {
                            if let Some(reply) = peer.handle(&p) {
                                self.link.send(&reply.encode())?;
                            }
                        }
                        None => return Err(io::Error::other(
                            "Llegan los propios paquetes del PC: el puerto está en bucle. Usa --sim",
                        )),
                    }
                } else if self.sim.is_none() || p.kind.is_ascii_lowercase() {
                    self.ready.push_back(p);
                }
            }
        }
    }
}

pub fn pattern(size: usize) -> Vec<u8> {
    (0..size).map(|pos| (size + pos * 31 + (pos >> 8)) as u8).collect()
}

pub struct Report {
    #[allow(dead_code)] // solo lo leen los tests
    pub sizes: Vec<(usize, f64)>,
    pub sustained: f64,
    pub rtt: (f64, f64),
}

impl Report {
    pub fn passes(&self) -> bool {
        self.sustained >= 200.0 && self.rtt.0 < 20.0
    }
}

// 4 en vuelo: con 8 se desbordan colas MIDI (la entrada ALSA de Wine es de 200 eventos).
const WINDOW: usize = 4;

fn hello<L: Link>(w: &mut Wire<L>, wait: Duration) -> io::Result<u16> {
    let limit = Instant::now() + wait;
    loop {
        w.send(&Packet::new(b'S', 0, &[]))?;
        match w.next(Duration::from_secs(1)) {
            Ok(p) if p.kind == b'l' => {
                if p.payload != HELLO {
                    return Err(io::Error::other("Saludo de laboratorio incorrecto"));
                }
                return Ok(0);
            }
            Ok(_) => {}
            Err(e) if e.kind() == io::ErrorKind::TimedOut => {
                if Instant::now() >= limit {
                    return Err(io::Error::new(
                        io::ErrorKind::TimedOut,
                        "La tablet no responde. Elige «MIDI» en la notificación USB y abre Dual Lab MIDI",
                    ));
                }
            }
            Err(e) => return Err(e),
        }
    }
}

/// Envía `data` en paquetes con ventana deslizante y comprueba cada eco.
fn exchange<L: Link>(w: &mut Wire<L>, seq: &mut u16, data: &[u8], window: usize) -> io::Result<f64> {
    let chunks: Vec<&[u8]> = data.chunks(MAX_PAYLOAD).collect();
    let first = seq.wrapping_add(1);
    let (mut sent, mut got) = (0, 0);
    let start = Instant::now();
    while got < chunks.len() {
        while sent < chunks.len() && sent - got < window {
            *seq = seq.wrapping_add(1);
            w.send(&Packet::new(b'D', *seq, chunks[sent]))?;
            sent += 1;
        }
        let p = w.next(Duration::from_secs(3))?;
        if p.kind != b'd' {
            continue; // saludos repetidos o latidos atrasados
        }
        let want = first.wrapping_add(got as u16);
        if p.seq != want {
            return Err(io::Error::other(format!(
                "Paquete perdido o desordenado: esperaba {want}, llegó {}", p.seq
            )));
        }
        if p.payload != chunks[got] {
            return Err(io::Error::other(format!("Eco incorrecto en {} bytes", data.len())));
        }
        got += 1;
    }
    Ok(start.elapsed().as_secs_f64())
}

pub fn probe<L: Link>(w: &mut Wire<L>, wait: Duration) -> io::Result<Report> {
    let mut seq = hello(w, wait)?;
    let mut sizes = Vec::new();
    for size in [1, 16383, 16384, 16385, 65536] {
        let secs = exchange(w, &mut seq, &pattern(size), WINDOW)?;
        let kbs = size as f64 / 1024.0 / secs;
        eprintln!("Eco correcto · {size} bytes · {:.1} ms · {kbs:.0} KB/s", secs * 1000.0);
        sizes.push((size, kbs));
    }
    let big = pattern(1 << 20);
    let secs = exchange(w, &mut seq, &big, WINDOW)?;
    let sustained = 1024.0 / secs;
    eprintln!("Caudal sostenido (1 MiB, ida y vuelta) · {sustained:.0} KB/s");
    let ping = pattern(1024);
    let mut times = Vec::new();
    for _ in 0..50 {
        times.push(exchange(w, &mut seq, &ping, 1)? * 1000.0);
    }
    times.sort_by(f64::total_cmp);
    let rtt = (times[25], times[47]);
    eprintln!("Ida y vuelta de 1 KB · mediana {:.2} ms · p95 {:.2} ms", rtt.0, rtt.1);
    Ok(Report { sizes, sustained, rtt })
}

/// Latidos hasta que la tablet pide cerrar o se corta el cable.
pub fn heartbeat<L: Link>(w: &mut Wire<L>, rounds: u32, pause: Duration) -> io::Result<bool> {
    for i in 0..rounds {
        std::thread::sleep(pause);
        w.send(&Packet::new(b'H', i as u16, &[]))?;
        loop {
            let p = w.next(Duration::from_secs(3))?;
            match p.kind {
                b'h' => break,
                b'c' => return Ok(true),
                b'd' | b'l' => continue,
                _ => return Err(io::Error::other("Respuesta de control incorrecta")),
            }
        }
    }
    Ok(false)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pack_roundtrip_all_lengths() {
        for len in 0..40 {
            let raw: Vec<u8> = (0..len).map(|i| (i * 73 + 200) as u8).collect();
            let enc = pack7(&raw);
            assert!(enc.iter().all(|b| *b < 0x80));
            assert_eq!(unpack7(&enc).unwrap(), raw);
        }
        assert_eq!(pack7(&[0x80, 0x01]), vec![0x01, 0x00, 0x01]);
    }

    #[test]
    fn crc_reference() {
        assert_eq!(crc32(b"123456789"), 0xCBF4_3926);
    }

    #[test]
    fn parser_any_split_and_noise() {
        let a = Packet::new(b'D', 7, &pattern(1024));
        let b = Packet::new(b'H', 65535, &[]);
        let mut stream = vec![0x90, 0x40, 0x7f]; // nota suelta
        stream.extend(a.encode());
        stream.extend([0xF0, 0x41, 0x10, 0xF7]); // SysEx de otro fabricante
        let mut wb = b.encode();
        wb.insert(5, 0xF8); // reloj intercalado
        stream.extend(wb);
        for step in [1, 2, 3, 63, 64, 512, 4096] {
            let mut parser = Parser::default();
            let mut out = Vec::new();
            for piece in stream.chunks(step) {
                parser.feed(piece, &mut out);
            }
            let got: Vec<Packet> = out.into_iter().map(Result::unwrap).collect();
            assert_eq!(got, vec![a.clone(), b.clone()], "trozos de {step}");
        }
    }

    #[test]
    fn parser_rejects_damage() {
        let mut wire = Packet::new(b'D', 1, b"hola").encode();
        wire[6] ^= 0x01;
        let mut out = Vec::new();
        Parser::default().feed(&wire, &mut out);
        assert!(out[0].is_err());
        let mut long = vec![0xF0, 0x7D];
        long.extend(std::iter::repeat_n(0, MAX_BODY + 10));
        long.push(0xF7);
        let mut out = Vec::new();
        Parser::default().feed(&long, &mut out);
        assert_eq!(out[0], Err("SysEx demasiado largo"));
    }

    /// Bucle en memoria, como Midi Through: todo lo enviado vuelve.
    struct Loop {
        queue: VecDeque<Vec<u8>>,
        split: usize,
        drop_at: Option<usize>,
        count: usize,
    }
    impl Link for Loop {
        fn send(&mut self, wire: &[u8]) -> io::Result<()> {
            self.count += 1;
            if self.drop_at == Some(self.count) {
                return Ok(());
            }
            for piece in wire.chunks(self.split) {
                self.queue.push_back(piece.to_vec());
            }
            Ok(())
        }
        fn recv(&mut self, _: Duration) -> io::Result<Vec<u8>> {
            self.queue.pop_front().ok_or(io::ErrorKind::TimedOut.into())
        }
    }

    #[test]
    fn simulated_tablet_full_probe() {
        for split in [1, 7, 512, 4096] {
            let link = Loop { queue: VecDeque::new(), split, drop_at: None, count: 0 };
            let mut w = Wire::new(link, Some(Peer { close_after: Some(3), ..Default::default() }));
            let report = probe(&mut w, Duration::from_secs(1)).unwrap();
            assert_eq!(report.sizes.len(), 5);
            assert!(heartbeat(&mut w, 10, Duration::ZERO).unwrap());
        }
    }

    #[test]
    fn lost_packet_is_reported() {
        let link = Loop { queue: VecDeque::new(), split: 64, drop_at: Some(40), count: 0 };
        let mut w = Wire::new(link, Some(Peer::default()));
        let err = probe(&mut w, Duration::from_secs(1)).err().unwrap().to_string();
        assert!(err.contains("perdido") || err.contains("timed out") || err.contains("TimedOut"), "{err}");
    }

    #[test]
    fn loopback_without_sim_is_detected() {
        let link = Loop { queue: VecDeque::new(), split: 64, drop_at: None, count: 0 };
        let mut w = Wire::new(link, None);
        let err = probe(&mut w, Duration::from_secs(1)).err().unwrap().to_string();
        assert!(err.contains("bucle"), "{err}");
    }
}
