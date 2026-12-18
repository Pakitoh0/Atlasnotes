//! Prueba AOA manual. No crea túneles, procesos de navegador ni servicios.
mod usbfs;
use std::{
    io::{self, Read, Write},
    thread,
    time::Duration,
};

trait Link {
    fn send(&mut self, data: &mut [u8]) -> io::Result<()>;
    fn receive(&mut self, data: &mut [u8], timeout: u32) -> io::Result<()>;
}

struct Pipes;
impl Link for Pipes {
    fn send(&mut self, data: &mut [u8]) -> io::Result<()> {
        let mut out = io::stdout().lock();
        out.write_all(data)?;
        out.flush()
    }
    fn receive(&mut self, data: &mut [u8], _: u32) -> io::Result<()> {
        io::stdin().read_exact(data)
    }
}

fn probe(link: &mut impl Link) -> io::Result<()> {
    let mut hello = [0; 10];
    link.receive(&mut hello, 45000)?;
    if &hello != b"DUAL-LAB-1" {
        return Err(io::Error::other("Saludo de laboratorio incorrecto"));
    }
    for size in [1, 16383, 16384, 16385, 65536] {
        let mut expected: Vec<u8> = (0..size)
            .map(|pos| (size + pos * 31 + (pos >> 8)) as u8)
            .collect();
        let mut received = vec![0; size];
        for (src, dst) in expected.chunks_mut(16384).zip(received.chunks_mut(16384)) {
            link.send(src)?;
            link.receive(dst, 3000)?;
        }
        if received != expected {
            return Err(io::Error::other(format!("Eco incorrecto en {size} bytes")));
        }
        eprintln!("Eco correcto · {size} bytes");
    }
    Ok(())
}

fn run() -> io::Result<()> {
    let args: Vec<_> = std::env::args().skip(1).collect();
    match args.as_slice() {
        [mode] if mode == "--stdio" => {
            let mut pipes = Pipes;
            probe(&mut pipes)?;
            pipes.send(&mut [0x55])?;
            let mut reply = [0xff];
            pipes.receive(&mut reply, 3000)?;
            if reply != [0x55] {
                return Err(io::Error::other("Falta el latido de prueba"));
            }
            pipes.send(&mut [0x55])?;
            pipes.receive(&mut reply, 3000)?;
            if reply != [0] {
                return Err(io::Error::other("Falta la confirmación de cierre"));
            }
        }
        [mode, name] if mode == "--check" => {
            usbfs::check(&usbfs::port(name)?)?;
            eprintln!("Tablet accesible. No se ha cambiado el modo USB.");
        }
        [mode, name] if mode == "--start" => {
            let mut device = usbfs::Device::connect(&usbfs::port(name)?)?;
            eprintln!("Autoriza AtlasNotes Dual Lab en la tablet (45 s).");
            probe(&mut device)?;
            eprintln!("Eco validado. Cierra la prueba en la tablet o retira el cable (60 s).");
            for _ in 0..240 {
                thread::sleep(Duration::from_millis(250));
                let mut reply = [0xff];
                let result = device
                    .send(&mut [0x55])
                    .and_then(|_| device.receive(&mut reply, 3000));
                if let Err(e) = result {
                    if e.raw_os_error() == Some(19) {
                        eprintln!("Cable desconectado. Comprueba que la tablet responde.");
                        return Ok(());
                    }
                    return Err(e);
                }
                match reply[0] {
                    0 => {
                        eprintln!("Cierre solicitado por la tablet.");
                        return Ok(());
                    }
                    0x55 => {}
                    _ => return Err(io::Error::other("Respuesta de control incorrecta")),
                }
            }
            return Err(io::Error::other(
                "Prueba de cierre pendiente. Desconecta el cable.",
            ));
        }
        _ => {
            return Err(io::Error::other(
                "Uso: dual-lab --check PUERTO | --start PUERTO | --stdio",
            ))
        }
    }
    Ok(())
}
fn main() -> std::process::ExitCode {
    match run() {
        Ok(()) => std::process::ExitCode::SUCCESS,
        Err(e) => {
            eprintln!("Dual Lab · {e}");
            std::process::ExitCode::FAILURE
        }
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn port_is_not_a_path() {
        for value in ["../3-2", "/tmp/x", "3-2:1.0", "3-2/..", "usb1", ""] {
            assert!(usbfs::port(value).is_err())
        }
        assert!(usbfs::port("3-2.1").is_ok());
    }
    struct Broken {
        hello: bool,
    }
    impl Link for Broken {
        fn send(&mut self, _: &mut [u8]) -> io::Result<()> {
            Ok(())
        }
        fn receive(&mut self, b: &mut [u8], _: u32) -> io::Result<()> {
            if self.hello {
                b.copy_from_slice(b"DUAL-LAB-1");
                self.hello = false;
            }
            Ok(())
        }
    }
    #[test]
    fn reject_bad_greeting() {
        assert!(probe(&mut Broken { hello: false })
            .unwrap_err()
            .to_string()
            .contains("Saludo"));
    }
    #[test]
    fn reject_bad_echo() {
        assert!(probe(&mut Broken { hello: true })
            .unwrap_err()
            .to_string()
            .contains("Eco incorrecto"));
    }
}
