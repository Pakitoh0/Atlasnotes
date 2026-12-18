//! Enlace sobre cualquier flujo de bytes: rawmidi de ALSA o tuberías del test JVM.
use crate::proto::Link;
use std::{
    io::{self, Read, Write},
    sync::mpsc::{self, Receiver, RecvTimeoutError},
    thread,
    time::Duration,
};

pub struct Stream {
    out: Box<dyn Write + Send>,
    rx: Receiver<io::Result<Vec<u8>>>,
}

impl Stream {
    pub fn new(mut input: impl Read + Send + 'static, out: Box<dyn Write + Send>) -> Self {
        let (tx, rx) = mpsc::channel();
        thread::Builder::new()
            .name("midi-lector".into())
            .spawn(move || {
                let mut buf = [0u8; 4096];
                loop {
                    let item = match input.read(&mut buf) {
                        Ok(0) => Err(io::Error::new(io::ErrorKind::UnexpectedEof, "Conexión MIDI cerrada")),
                        Ok(n) => Ok(buf[..n].to_vec()),
                        Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
                        Err(e) => Err(e),
                    };
                    let end = item.is_err();
                    if tx.send(item).is_err() || end {
                        break;
                    }
                }
            })
            .expect("hilo lector");
        Stream { out, rx }
    }
}

impl Link for Stream {
    fn send(&mut self, wire: &[u8]) -> io::Result<()> {
        self.out.write_all(wire)?;
        self.out.flush()
    }
    fn recv(&mut self, timeout: Duration) -> io::Result<Vec<u8>> {
        match self.rx.recv_timeout(timeout) {
            Ok(item) => item,
            Err(RecvTimeoutError::Timeout) => Err(io::ErrorKind::TimedOut.into()),
            Err(RecvTimeoutError::Disconnected) => Err(io::ErrorKind::BrokenPipe.into()),
        }
    }
}

#[cfg(target_os = "linux")]
pub mod alsa {
    //! rawmidi del núcleo: /dev/snd/midiCxDy. Sin bibliotecas.
    use super::Stream;
    use std::{fs, io, path::PathBuf};

    pub struct Port {
        pub path: PathBuf,
        pub name: String,
        pub usb: Option<String>,
    }

    pub fn list() -> Vec<Port> {
        let mut ports = Vec::new();
        let Ok(dir) = fs::read_dir("/dev/snd") else { return ports };
        for entry in dir.flatten() {
            let file = entry.file_name().to_string_lossy().into_owned();
            let Some(rest) = file.strip_prefix("midiC") else { continue };
            let Some((card, _)) = rest.split_once('D') else { continue };
            let base = format!("/proc/asound/card{card}");
            let read = |k: &str| fs::read_to_string(format!("{base}/{k}")).ok().map(|s| s.trim().to_owned());
            ports.push(Port {
                path: entry.path(),
                name: read("id").unwrap_or_else(|| format!("card{card}")),
                usb: read("usbid"),
            });
        }
        ports.sort_by(|a, b| a.path.cmp(&b.path));
        ports
    }

    pub fn open(choice: Option<&str>) -> io::Result<(Stream, String)> {
        let ports = list();
        let port = match choice {
            Some(c) => ports.into_iter().find(|p| p.path.to_string_lossy() == c || p.name.contains(c)),
            None => {
                let mut usb: Vec<_> = ports.into_iter().filter(|p| p.usb.is_some()).collect();
                if usb.len() == 1 { usb.pop() } else { None }
            }
        }
        .ok_or_else(|| io::Error::other("Puerto MIDI no encontrado o ambiguo. Usa --list y pásalo"))?;
        let file = fs::OpenOptions::new().read(true).write(true).open(&port.path)
            .map_err(|e| io::Error::new(e.kind(), format!("{}: {e}", port.path.display())))?;
        let reader = file.try_clone()?;
        let label = format!("{} ({})", port.name, port.path.display());
        Ok((Stream::new(reader, Box::new(file)), label))
    }
}
