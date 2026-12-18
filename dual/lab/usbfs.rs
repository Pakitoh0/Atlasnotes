//! Backend síncrono de laboratorio. ABI de linux/usbdevice_fs.h para Linux de 64 bits.
#[cfg(not(all(
    target_os = "linux",
    any(target_arch = "x86_64", target_arch = "aarch64")
)))]
compile_error!("El laboratorio usbfs requiere Linux x86_64 o aarch64.");

use std::{
    fs::{self, File, OpenOptions},
    io::{self, Read},
    os::fd::AsRawFd,
    path::{Path, PathBuf},
    thread,
    time::{Duration, Instant},
};

#[repr(C)]
struct Control {
    kind: u8,
    request: u8,
    value: u16,
    index: u16,
    length: u16,
    timeout: u32,
    data: *mut u8,
}
#[repr(C)]
struct Bulk {
    endpoint: u32,
    length: u32,
    timeout: u32,
    data: *mut u8,
}
const _: () = assert!(size_of::<Control>() == 24 && size_of::<Bulk>() == 24);
const CONTROL: u64 = 0xc0185500;
const BULK: u64 = 0xc0185502;
const CLAIM: u64 = 0x8004550f;
unsafe extern "C" {
    fn ioctl(fd: i32, request: u64, ...) -> i32;
}

fn count(n: i32) -> io::Result<usize> {
    if n < 0 {
        Err(io::Error::last_os_error())
    } else {
        Ok(n as usize)
    }
}

fn control(file: &File, kind: u8, request: u8, index: u16, data: &mut [u8]) -> io::Result<()> {
    let mut op = Control {
        kind,
        request,
        value: 0,
        index,
        length: data.len() as u16,
        timeout: 1500,
        data: data.as_mut_ptr(),
    };
    // SAFETY: petición síncrona, estructura y búfer permanecen vivos hasta el retorno.
    let n = count(unsafe { ioctl(file.as_raw_fd(), CONTROL, &mut op as *mut Control) })?;
    if n != data.len() {
        return Err(io::Error::other("Respuesta de control USB incompleta"));
    }
    Ok(())
}

fn start(mut request: impl FnMut(u8, u8, u16, &mut [u8]) -> io::Result<()>) -> io::Result<()> {
    let mut version = [0; 2];
    request(0xc0, 51, 0, &mut version)?;
    if u16::from_le_bytes(version) == 0 {
        return Err(io::Error::other("La tablet no admite AOA"));
    }
    for (index, text) in [
        (0, "AtlasNotes"),
        (1, "Dual Lab"),
        (2, "AtlasNotes USB echo"),
        (3, "1"),
        (5, "0123456789abcdefghijklmnopqrstuvwxyzABCDEFg"),
    ] {
        let mut bytes = text.as_bytes().to_vec();
        bytes.push(0);
        request(0x40, 52, index, &mut bytes)?;
    }
    request(0x40, 53, 0, &mut [])
}

fn attr(root: &Path, key: &str) -> io::Result<String> {
    Ok(fs::read_to_string(root.join(key))?.trim().to_owned())
}
fn number(root: &Path, key: &str, radix: u32) -> io::Result<u16> {
    u16::from_str_radix(&attr(root, key)?, radix).map_err(io::Error::other)
}

pub fn port(name: &str) -> io::Result<PathBuf> {
    if name.is_empty()
        || !name.starts_with(|c: char| c.is_ascii_digit())
        || !name.contains('-')
        || !name
            .bytes()
            .all(|c| c.is_ascii_digit() || c == b'-' || c == b'.')
    {
        return Err(io::Error::other("Indica un puerto físico, por ejemplo 3-2"));
    }
    Ok(Path::new("/sys/bus/usb/devices").join(name))
}

fn ids(root: &Path) -> io::Result<(u16, u16)> {
    Ok((
        number(root, "idVendor", 16)?,
        number(root, "idProduct", 16)?,
    ))
}

// Limitar la prueba al perfil observado. Nunca reclamar MTP ni la interfaz ADB.
const TABLET: (u16, u16) = (0x04e8, 0x6860);
const ACCESSORY: (u16, u16) = (0x18d1, 0x2d00);
fn open(root: &Path, expected: (u16, u16)) -> io::Result<File> {
    if ids(root)? != expected {
        return Err(io::Error::other(
            "El dispositivo no coincide con el perfil del laboratorio",
        ));
    }
    let bus = number(root, "busnum", 10)?;
    let dev = number(root, "devnum", 10)?;
    let node = format!("/dev/bus/usb/{bus:03}/{dev:03}");
    let mut file = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&node)
        .map_err(|e| io::Error::new(e.kind(), format!("{node}: {e}")))?;
    let mut descriptor = [0; 18];
    file.read_exact(&mut descriptor)?;
    let vid = u16::from_le_bytes([descriptor[8], descriptor[9]]);
    let pid = u16::from_le_bytes([descriptor[10], descriptor[11]]);
    if descriptor[..2] != [18, 1] || (vid, pid) != expected || number(root, "devnum", 10)? != dev {
        return Err(io::Error::other(
            "El dispositivo cambió durante la apertura",
        ));
    }
    Ok(file)
}

pub fn check(root: &Path) -> io::Result<()> {
    open(root, TABLET).map(drop)
}

fn endpoints(interface: &Path) -> io::Result<(u8, u8)> {
    let mut input = None;
    let mut output = None;
    for item in fs::read_dir(interface)? {
        let item = item?;
        if !item.file_name().to_string_lossy().starts_with("ep_") {
            continue;
        }
        let ep = item.path();
        if attr(&ep, "type")? != "Bulk" {
            continue;
        }
        let address =
            u8::try_from(number(&ep, "bEndpointAddress", 16)?).map_err(io::Error::other)?;
        let slot = if address & 128 != 0 {
            &mut input
        } else {
            &mut output
        };
        if address & 0x70 != 0 || address & 15 == 0 || slot.replace(address).is_some() {
            return Err(io::Error::other("Extremos USB ambiguos"));
        }
    }
    input
        .zip(output)
        .ok_or_else(|| io::Error::other("Interfaz USB incompleta"))
}

pub struct Device {
    file: File,
    input: u8,
    output: u8,
}
impl Device {
    pub fn connect(root: &Path) -> io::Result<Self> {
        {
            let file = open(root, TABLET)?;
            start(|kind, code, index, data| control(&file, kind, code, index, data))?;
        }
        let limit = Instant::now() + Duration::from_secs(12);
        loop {
            thread::sleep(Duration::from_millis(100));
            if Instant::now() >= limit {
                return Err(io::Error::new(
                    io::ErrorKind::TimedOut,
                    "No apareció 18d1:2d00 en el mismo puerto. Revisa los permisos USB.",
                ));
            }
            match ids(root) {
                Ok(ACCESSORY) => {}
                Ok((0x18d1, 0x2d01)) => return Err(io::Error::other(
                    "AOA con ADB activo. Desactiva la depuración USB para validar el laboratorio.",
                )),
                Ok(TABLET) | Err(_) => continue,
                _ => return Err(io::Error::other("Se conectó otro dispositivo")),
            }
            let interface = root.join(format!(
                "{}:1.0",
                root.file_name().unwrap().to_string_lossy()
            ));
            let Ok((input, output)) = endpoints(&interface) else {
                continue;
            };
            let file = match open(root, ACCESSORY) {
                Err(e)
                    if matches!(
                        e.kind(),
                        io::ErrorKind::PermissionDenied | io::ErrorKind::NotFound
                    ) =>
                {
                    continue
                }
                x => x?,
            };
            let mut index = 0u32;
            // SAFETY: usbfs copia un unsigned int. El cierre de file libera la interfaz.
            count(unsafe { ioctl(file.as_raw_fd(), CLAIM, &mut index as *mut u32) })?;
            return Ok(Self {
                file,
                input,
                output,
            });
        }
    }
    fn transfer(&self, endpoint: u8, bytes: &mut [u8], timeout: u32) -> io::Result<usize> {
        assert!((1..=16384).contains(&bytes.len()));
        let mut op = Bulk {
            endpoint: endpoint.into(),
            length: bytes.len() as u32,
            timeout,
            data: bytes.as_mut_ptr(),
        };
        // SAFETY: operación síncrona, sin retención del puntero por usbfs.
        count(unsafe { ioctl(self.file.as_raw_fd(), BULK, &mut op as *mut Bulk) })
    }
}
impl super::Link for Device {
    fn send(&mut self, bytes: &mut [u8]) -> io::Result<()> {
        if self.transfer(self.output, bytes, 3000)? != bytes.len() {
            return Err(io::Error::other("Envío USB incompleto"));
        }
        Ok(())
    }
    fn receive(&mut self, bytes: &mut [u8], timeout: u32) -> io::Result<()> {
        let mut pos = 0;
        let deadline = Instant::now() + Duration::from_millis(timeout.into());
        while pos < bytes.len() {
            let ms = deadline
                .saturating_duration_since(Instant::now())
                .as_millis() as u32;
            if ms == 0 {
                return Err(io::ErrorKind::TimedOut.into());
            }
            let n = self.transfer(self.input, &mut bytes[pos..], ms)?;
            if n == 0 {
                continue;
            }
            pos += n;
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn handshake_order_and_fields() {
        let mut calls = Vec::new();
        start(|kind, code, index, bytes| {
            calls.push((kind, code, index, bytes.to_vec()));
            if code == 51 {
                bytes.copy_from_slice(&2u16.to_le_bytes())
            }
            Ok(())
        })
        .unwrap();
        assert_eq!(calls[0], (0xc0, 51, 0, vec![0, 0]));
        assert_eq!(calls[1], (0x40, 52, 0, b"AtlasNotes\0".to_vec()));
        assert_eq!(calls[2], (0x40, 52, 1, b"Dual Lab\0".to_vec()));
        assert_eq!(calls[4], (0x40, 52, 3, b"1\0".to_vec()));
        assert_eq!(calls[5].2, 5);
        assert_eq!(calls[5].3.len(), 44);
        assert_eq!(calls[5].3.last(), Some(&0));
        assert_eq!(calls[6], (0x40, 53, 0, Vec::new()));
        assert_eq!(calls.len(), 7);
    }

    #[test]
    fn no_switch_without_support() {
        assert!(start(|_, code, _, _| {
            assert_eq!(code, 51);
            Ok(())
        })
        .is_err());
    }

    #[test]
    fn no_switch_if_descriptors_fail() {
        assert!(start(|_, code, _, data| {
            match code {
                51 => {
                    data[0] = 1;
                    Ok(())
                }
                52 => Err(io::ErrorKind::TimedOut.into()),
                _ => panic!("No se debe cambiar de modo"),
            }
        })
        .is_err());
    }
}
