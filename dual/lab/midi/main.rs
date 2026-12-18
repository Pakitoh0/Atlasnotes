//! Dual Lab MIDI: comprueba si el modo MIDI USB sirve como transporte de Dual
//! sin drivers ni depuración USB. Solo intercambia patrones públicos de prueba.
mod proto;
mod stream;
#[cfg(windows)]
mod winmm;

use proto::{heartbeat, probe, Peer, Wire};
use std::{io, time::Duration};

fn finish<L: proto::Link>(w: &mut Wire<L>, label: &str, physical: bool) -> io::Result<()> {
    eprintln!("Puerto: {label}");
    let report = probe(w, Duration::from_secs(if physical { 60 } else { 5 }))?;
    eprintln!(
        "{}: caudal {:.0} KB/s (mínimo 200) · ida y vuelta {:.2} ms (máximo 20)",
        if report.passes() { "APTO" } else { "NO APTO" },
        report.sustained,
        report.rtt.0
    );
    if w.sim.is_some() {
        eprintln!("Simulación: el bus lleva cada paquete dos veces y no hay tablet ni driver USB reales.");
    }
    if physical {
        eprintln!("Eco validado. Pulsa «Cerrar prueba» en la tablet o retira el cable (60 s).");
        match heartbeat(w, 240, Duration::from_millis(250)) {
            Ok(true) => eprintln!("Cierre solicitado por la tablet."),
            Ok(false) => return Err(io::Error::other("Prueba de cierre pendiente. Desconecta el cable.")),
            Err(e) => eprintln!("Conexión terminada: {e}. Comprueba que la tablet responde."),
        }
    }
    Ok(())
}

fn run() -> io::Result<()> {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let arg = |i: usize| args.get(i).map(String::as_str);
    match arg(0) {
        Some("--stdio") => {
            let link = stream::Stream::new(io::stdin(), Box::new(io::stdout()));
            let mut w = Wire::new(link, None);
            probe(&mut w, Duration::from_secs(5))?;
            if !heartbeat(&mut w, 10, Duration::ZERO)? {
                return Err(io::Error::other("Falta la confirmación de cierre"));
            }
        }
        Some("--list") => {
            #[cfg(target_os = "linux")]
            for p in stream::alsa::list() {
                println!("{} · {} · {}", p.path.display(), p.name, p.usb.as_deref().unwrap_or("no USB"));
            }
            #[cfg(windows)]
            {
                let (ins, outs) = winmm::list();
                println!("Entradas: {ins:?}\nSalidas: {outs:?}");
            }
        }
        Some(mode @ ("--start" | "--sim")) => {
            let sim = (mode == "--sim").then(Peer::default);
            let physical = sim.is_none();
            #[cfg(target_os = "linux")]
            {
                let (link, label) = stream::alsa::open(arg(1))?;
                finish(&mut Wire::new(link, sim), &label, physical)?;
            }
            #[cfg(windows)]
            {
                let (link, label) = winmm::Port::open(arg(1))?;
                finish(&mut Wire::new(link, sim), &label, physical)?;
            }
        }
        _ => {
            return Err(io::Error::other(
                "Uso: dual-midi --list | --start [PUERTO] | --sim PUERTO | --stdio",
            ))
        }
    }
    Ok(())
}

fn main() -> std::process::ExitCode {
    match run() {
        Ok(()) => std::process::ExitCode::SUCCESS,
        Err(e) => {
            eprintln!("Dual Lab MIDI · {e}");
            std::process::ExitCode::FAILURE
        }
    }
}
