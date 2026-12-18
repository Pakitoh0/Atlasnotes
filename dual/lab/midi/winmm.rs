//! MIDI de Windows con winmm.dll (incluida en el sistema). Sin crates ni drivers.
//! Entrada sin callback: se sondean los búferes SysEx marcados MHDR_DONE.
#![allow(non_snake_case, non_camel_case_types)]
use crate::proto::Link;
use std::{
    io, mem, ptr,
    thread,
    time::{Duration, Instant},
};

type HANDLE = isize;
const MHDR_DONE: u32 = 1;
const CALLBACK_NULL: u32 = 0;
const BUFFERS: usize = 32;
const BUFSIZE: usize = 4096;

#[repr(C)]
struct MIDIHDR {
    lpData: *mut u8,
    dwBufferLength: u32,
    dwBytesRecorded: u32,
    dwUser: usize,
    dwFlags: u32,
    lpNext: *mut MIDIHDR,
    reserved: usize,
    dwOffset: u32,
    dwReserved: [usize; 8],
}
#[repr(C)]
struct MIDIINCAPSW {
    wMid: u16,
    wPid: u16,
    vDriverVersion: u32,
    szPname: [u16; 32],
    dwSupport: u32,
}
#[repr(C)]
struct MIDIOUTCAPSW {
    wMid: u16,
    wPid: u16,
    vDriverVersion: u32,
    szPname: [u16; 32],
    wTechnology: u16,
    wVoices: u16,
    wNotes: u16,
    wChannelMask: u16,
    dwSupport: u32,
}

#[link(name = "winmm")]
unsafe extern "system" {
    fn midiInGetNumDevs() -> u32;
    fn midiOutGetNumDevs() -> u32;
    fn midiInGetDevCapsW(id: usize, caps: *mut MIDIINCAPSW, size: u32) -> u32;
    fn midiOutGetDevCapsW(id: usize, caps: *mut MIDIOUTCAPSW, size: u32) -> u32;
    fn midiInOpen(h: *mut HANDLE, id: u32, cb: usize, inst: usize, flags: u32) -> u32;
    fn midiOutOpen(h: *mut HANDLE, id: u32, cb: usize, inst: usize, flags: u32) -> u32;
    fn midiInPrepareHeader(h: HANDLE, hdr: *mut MIDIHDR, size: u32) -> u32;
    fn midiInUnprepareHeader(h: HANDLE, hdr: *mut MIDIHDR, size: u32) -> u32;
    fn midiInAddBuffer(h: HANDLE, hdr: *mut MIDIHDR, size: u32) -> u32;
    fn midiInStart(h: HANDLE) -> u32;
    fn midiInReset(h: HANDLE) -> u32;
    fn midiInClose(h: HANDLE) -> u32;
    fn midiOutPrepareHeader(h: HANDLE, hdr: *mut MIDIHDR, size: u32) -> u32;
    fn midiOutUnprepareHeader(h: HANDLE, hdr: *mut MIDIHDR, size: u32) -> u32;
    fn midiOutLongMsg(h: HANDLE, hdr: *mut MIDIHDR, size: u32) -> u32;
    fn midiOutReset(h: HANDLE) -> u32;
    fn midiOutClose(h: HANDLE) -> u32;
}

fn check(code: u32, what: &str) -> io::Result<()> {
    if code == 0 { Ok(()) } else { Err(io::Error::other(format!("{what}: error MMSYSERR {code}"))) }
}
fn name(raw: &[u16; 32]) -> String {
    let end = raw.iter().position(|c| *c == 0).unwrap_or(32);
    String::from_utf16_lossy(&raw[..end])
}
fn blank() -> MIDIHDR {
    // SAFETY: estructura C sin invariantes; todo a cero es válido.
    unsafe { mem::zeroed() }
}
const HDR: u32 = mem::size_of::<MIDIHDR>() as u32;

pub fn list() -> (Vec<String>, Vec<String>) {
    let mut ins = Vec::new();
    let mut outs = Vec::new();
    // SAFETY: estructuras de salida del tamaño indicado.
    unsafe {
        for i in 0..midiInGetNumDevs() {
            let mut c: MIDIINCAPSW = mem::zeroed();
            if midiInGetDevCapsW(i as usize, &mut c, mem::size_of_val(&c) as u32) == 0 {
                ins.push(name(&c.szPname));
            }
        }
        for i in 0..midiOutGetNumDevs() {
            let mut c: MIDIOUTCAPSW = mem::zeroed();
            if midiOutGetDevCapsW(i as usize, &mut c, mem::size_of_val(&c) as u32) == 0 {
                outs.push(name(&c.szPname));
            }
        }
    }
    (ins, outs)
}

fn pick(names: &[String], choice: Option<&str>, what: &str) -> io::Result<u32> {
    let hits: Vec<usize> = names
        .iter()
        .enumerate()
        .filter(|(_, n)| match choice {
            Some(c) => n.contains(c),
            None => !n.contains("Microsoft GS") && !n.contains("Wavetable"),
        })
        .map(|(i, _)| i)
        .collect();
    match hits.as_slice() {
        [one] => Ok(*one as u32),
        _ => Err(io::Error::other(format!(
            "Puerto MIDI de {what} no encontrado o ambiguo ({names:?}). Usa --list y pasa parte del nombre"
        ))),
    }
}

pub struct Port {
    input: HANDLE,
    output: HANDLE,
    headers: Box<[MIDIHDR]>,
    buffers: Vec<Vec<u8>>,
    next: usize,
}

// SAFETY: los manejadores de winmm pueden usarse desde otro hilo.
unsafe impl Send for Port {}

impl Port {
    pub fn open(choice: Option<&str>) -> io::Result<(Self, String)> {
        let (ins, outs) = list();
        let i = pick(&ins, choice, "entrada")?;
        let o = pick(&outs, choice, "salida")?;
        let label = format!("{} / {}", ins[i as usize], outs[o as usize]);
        let mut port = Port {
            input: 0,
            output: 0,
            headers: (0..BUFFERS).map(|_| blank()).collect(),
            buffers: (0..BUFFERS).map(|_| vec![0u8; BUFSIZE]).collect(),
            next: 0,
        };
        // SAFETY: búferes en el montón, vivos hasta Drop, que los retira antes de liberar.
        unsafe {
            check(midiOutOpen(&mut port.output, o, 0, 0, CALLBACK_NULL), "midiOutOpen")?;
            check(midiInOpen(&mut port.input, i, 0, 0, CALLBACK_NULL), "midiInOpen")?;
            for k in 0..BUFFERS {
                port.arm(k)?;
            }
            check(midiInStart(port.input), "midiInStart")?;
        }
        Ok((port, label))
    }

    unsafe fn arm(&mut self, k: usize) -> io::Result<()> {
        let h = &mut self.headers[k];
        *h = blank();
        h.lpData = self.buffers[k].as_mut_ptr();
        h.dwBufferLength = BUFSIZE as u32;
        unsafe {
            check(midiInPrepareHeader(self.input, h, HDR), "midiInPrepareHeader")?;
            check(midiInAddBuffer(self.input, h, HDR), "midiInAddBuffer")
        }
    }
}

impl Link for Port {
    fn send(&mut self, wire: &[u8]) -> io::Result<()> {
        let mut data = wire.to_vec();
        let mut h = blank();
        h.lpData = data.as_mut_ptr();
        h.dwBufferLength = data.len() as u32;
        h.dwBytesRecorded = data.len() as u32;
        // SAFETY: data y h viven hasta que el controlador marca MHDR_DONE y se retiran.
        unsafe {
            check(midiOutPrepareHeader(self.output, &mut h, HDR), "midiOutPrepareHeader")?;
            let sent = check(midiOutLongMsg(self.output, &mut h, HDR), "midiOutLongMsg");
            let deadline = Instant::now() + Duration::from_secs(3);
            while sent.is_ok() && ptr::read_volatile(&h.dwFlags) & MHDR_DONE == 0 {
                if Instant::now() > deadline {
                    midiOutReset(self.output);
                    break;
                }
                thread::sleep(Duration::from_micros(200));
            }
            let done = ptr::read_volatile(&h.dwFlags) & MHDR_DONE != 0;
            midiOutUnprepareHeader(self.output, &mut h, HDR);
            sent?;
            if !done {
                return Err(io::Error::new(io::ErrorKind::TimedOut, "El envío MIDI no terminó"));
            }
        }
        Ok(())
    }

    fn recv(&mut self, timeout: Duration) -> io::Result<Vec<u8>> {
        let deadline = Instant::now() + timeout;
        loop {
            let k = self.next;
            // SAFETY: lectura volátil de un campo que escribe el controlador.
            let flags = unsafe { ptr::read_volatile(&self.headers[k].dwFlags) };
            if flags & MHDR_DONE != 0 {
                let n = self.headers[k].dwBytesRecorded as usize;
                let bytes = self.buffers[k][..n.min(BUFSIZE)].to_vec();
                // SAFETY: el búfer ya fue devuelto por el controlador.
                unsafe {
                    midiInUnprepareHeader(self.input, &mut self.headers[k], HDR);
                    self.arm(k)?;
                }
                self.next = (k + 1) % BUFFERS;
                if n > 0 {
                    return Ok(bytes);
                }
                continue;
            }
            if Instant::now() >= deadline {
                return Err(io::ErrorKind::TimedOut.into());
            }
            thread::sleep(Duration::from_micros(500));
        }
    }
}

impl Drop for Port {
    fn drop(&mut self) {
        // SAFETY: Reset devuelve todos los búferes antes de retirarlos.
        unsafe {
            midiInReset(self.input);
            for h in self.headers.iter_mut() {
                midiInUnprepareHeader(self.input, h, HDR);
            }
            midiInClose(self.input);
            midiOutReset(self.output);
            midiOutClose(self.output);
        }
    }
}
