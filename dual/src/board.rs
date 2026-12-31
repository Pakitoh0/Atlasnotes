//! Pizarra de AtlasNotes Dual. La tablet envía cambios v2 y el navegador recibe una vista v1.
use serde_json::{json, Value};
use std::collections::{BTreeMap, HashMap, HashSet};

/// One stroke as the tablet sent it: ARGB, width and flat `[x0,y0,x1,y1,…]`.
type Stroke = (i64, f64, Vec<f64>);

/// Lo que hay bajo la tinta en la parte que se ve, como JPEG en base64, y dónde va.
pub(super) struct Picture {
    id: u64,
    rect: [f64; 4],
    /// `"jpeg"` o `"webp"`.
    pub(super) kind: &'static str,
    /// Generación del fondo en la tablet: al cambiar, las imágenes de otra ya no valen.
    generation: u64,
    pub(super) data: String,
}

/// Un fondo que llega a trozos; solo uno a la vez.
struct Incoming {
    id: u64,
    rect: [f64; 4],
    kind: &'static str,
    generation: u64,
    page: Option<u32>,
    parts: Vec<Option<String>>,
}

/// Un trozo de fondo ya validado.
struct Part {
    id: u64,
    index: usize,
    count: usize,
    rect: [f64; 4],
    kind: &'static str,
    generation: u64,
    /// Una página entera de una nota con PDF, en vez de la vista.
    page: Option<u32>,
    data: String,
}

/// Páginas de una nota: más que esto es un error de la tablet.
/// Fórmulas que se ofrecen a la vez y correcciones rechazadas que se recuerdan.
const MAX_FORMULAS: usize = 400;
const MAX_REFUSED: usize = 16;
const MAX_PAGES: u64 = 100_000;
/// Memoria para las páginas guardadas, en base64: al pasarse se olvidan las más antiguas.
const PAGE_BUDGET: usize = 256 << 20;

/// Trozos por fondo y tamaño de cada uno: unos 3 MB como mucho.
const MAX_PARTS: usize = 64;
const MAX_PART: usize = 60_000;
/// Zonas ya vistas que el navegador conserva: unos 16 fondos completos.
const MAX_PICTURES: usize = 16;

/// The tablet's ink, rebuilt from v2 deltas. Null for the browser until the tablet first speaks.
#[derive(Default)]
pub(super) struct Board {
    ready: bool,
    strokes: HashMap<i64, Stroke>,
    order: Vec<i64>,
    pub(super) edit: bool,
    pub(super) accepted: u64,
    page: Option<[f64; 2]>,
    /// Lo que se ve en la tablet `[izquierda, arriba, derecha, abajo]`, en el espacio de la tinta.
    view: Option<[f64; 4]>,
    /// Fondos completos, del más antiguo al más nuevo; los nuevos tapan a los viejos.
    pictures: Vec<Picture>,
    incoming: Option<Incoming>,
    /// Nota con PDF: el navegador avisa mientras llega el primer fondo.
    pdf: bool,
    /// Nota con PDF: cada página como su propia imagen, por índice. Debajo de las vistas.
    pages: BTreeMap<u32, Picture>,
    /// Páginas que tiene la nota, para el progreso «Enlazando PDF… N/M».
    page_count: Option<u32>,
    /// `"note"` o `"board"`; una app antigua no lo dice.
    doc: Option<&'static str>,
    /// La tablet sabe poner fórmulas escritas en el PC.
    pub(super) math: bool,
    /// Las fórmulas que se pueden corregir desde el PC; `None` si la tablet no sabe de esto.
    pub(super) formulas: Option<Vec<Value>>,
    /// Las últimas correcciones que la tablet no aplicó: `[número, motivo]`, y si había cambiado, su versión y LaTeX de ahora.
    refused: Vec<Value>,
}

/// One validated tablet message; nothing is applied until all of it parses.
#[derive(Default)]
pub(super) struct Delta {
    pub(super) reset: bool,
    page: Option<[f64; 2]>,
    add: Vec<(i64, Stroke)>,
    del: Vec<i64>,
    order: Option<Vec<i64>>,
    edit: Option<bool>,
    accepted: Option<u64>,
    view: Option<[f64; 4]>,
    bg: Option<Part>,
    pdf: Option<bool>,
    page_count: Option<u32>,
    doc: Option<&'static str>,
    math: Option<bool>,
    formulas: Option<Vec<Value>>,
    refused: Option<Vec<Value>>,
}

/// `[l, t, r, b]` con números finitos razonables y área no vacía.
fn rect(v: &Value) -> Option<[f64; 4]> {
    let a = v.as_array()?;
    if a.len() != 4 {
        return None;
    }
    let mut out = [0.0; 4];
    for (slot, n) in out.iter_mut().zip(a) {
        *slot = n.as_f64().filter(|x| x.is_finite() && x.abs() <= 1e8)?;
    }
    (out[2] > out[0] && out[3] > out[1]).then_some(out)
}

/// `[id, versión, izquierda, arriba, derecha, abajo, latex]`.
fn formula(v: &Value) -> bool {
    v.as_array().is_some_and(|a| {
        a.len() == 7
            && a[0].is_u64()
            && a[1].is_u64()
            && rect(&json!(a[2..6])).is_some()
            && a[6].as_str().is_some_and(|t| !t.is_empty() && t.encode_utf16().count() <= super::MAX_TEXT)
    })
}

fn part(v: &Value) -> Option<Part> {
    let count = usize::try_from(v.get("n")?.as_u64()?).ok()?;
    let index = usize::try_from(v.get("i")?.as_u64()?).ok()?;
    let data = v.get("d")?.as_str()?;
    let base64 = |c: char| c.is_ascii_alphanumeric() || c == '+' || c == '/' || c == '=';
    if !(1..=MAX_PARTS).contains(&count) || index >= count || data.is_empty() || data.len() > MAX_PART
        || !data.chars().all(base64)
    {
        return None;
    }
    Some(Part {
        id: v.get("id")?.as_u64()?,
        index,
        count,
        rect: rect(v.get("rect")?)?,
        kind: match v.get("t").map(Value::as_str) {
            None => "jpeg",
            Some(Some("jpeg")) => "jpeg",
            Some(Some("webp")) => "webp",
            _ => return None,
        },
        generation: match v.get("g") {
            None => 0,
            Some(g) => g.as_u64()?,
        },
        page: match v.get("p") {
            None => None,
            Some(p) => Some(u32::try_from(p.as_u64().filter(|p| *p < MAX_PAGES)?).ok()?),
        },
        data: data.to_string(),
    })
}

impl Delta {
    pub(super) fn parse(msg: &Value) -> Result<Option<Delta>, &'static str> {
        let obj = msg.as_object().ok_or("mensaje inválido")?;
        if obj.is_empty() {
            return Ok(None);
        }
        if obj.get("v") != Some(&json!(2)) {
            return Err("versión inválida");
        }
        let ids = |key: &str| -> Result<Option<Vec<i64>>, &'static str> {
            obj.get(key)
                .map(|v| {
                    v.as_array()
                        .ok_or("lista inválida")?
                        .iter()
                        .map(|id| id.as_i64().ok_or("id inválido"))
                        .collect()
                })
                .transpose()
        };
        let mut d = Delta {
            del: ids("del")?.unwrap_or_default(),
            order: ids("order")?,
            ..Delta::default()
        };
        if let Some(v) = obj.get("reset") {
            d.reset = v.as_bool().ok_or("reset inválido")?;
        }
        if let Some(page) = obj.get("page") {
            let Some([width, height]) = page.as_array().map(Vec::as_slice) else {
                return Err("tamaño de página inválido");
            };
            let dimension = |v: &Value| {
                v.as_f64()
                    .filter(|n| n.is_finite() && *n > 0.0)
                    .ok_or("dimensión inválida")
            };
            if !d.reset {
                return Err("página sin reinicio");
            }
            d.page = Some([dimension(width)?, dimension(height)?]);
        }
        if let Some(v) = obj.get("edit") {
            d.edit = Some(v.as_bool().ok_or("edit inválido")?);
        }
        if let Some(v) = obj.get("accepted") {
            d.accepted = Some(v.as_u64().ok_or("accepted inválido")?);
        }
        if let Some(v) = obj.get("view") {
            d.view = Some(rect(v).ok_or("vista inválida")?);
        }
        if let Some(v) = obj.get("bg") {
            d.bg = Some(part(v).ok_or("fondo inválido")?);
        }
        if let Some(v) = obj.get("pages") {
            let n = v.as_u64().filter(|n| *n <= MAX_PAGES).ok_or("páginas inválidas")?;
            d.page_count = Some(n as u32);
        }
        if let Some(v) = obj.get("pdf") {
            d.pdf = Some(v.as_bool().ok_or("pdf inválido")?);
        }
        // Un tipo desconocido se ignora: no merece cerrar la sesión.
        d.doc = match obj.get("doc").and_then(Value::as_str) {
            Some("note") => Some("note"),
            Some("board") => Some("board"),
            _ => None,
        };
        // La tablet acepta fórmulas del PC; una APK antigua no lo dice y la web no las ofrece.
        d.math = obj.get("math").and_then(Value::as_bool);
        // Una lista rara no cierra la sesión: solo se ofrecen las fórmulas que se entienden.
        d.formulas = obj.get("formulas").and_then(Value::as_array).map(|all| {
            all.iter().filter(|v| formula(v)).take(MAX_FORMULAS).cloned().collect()
        });
        d.refused = obj.get("refused").and_then(Value::as_array).map(|all| {
            let known = |v: &&Value| v.as_array().is_some_and(|a| a.len() >= 2 && a[0].is_u64() && a[1].is_string() && (a.len() == 2 || a.len() == 4 && a[2].is_u64() && a[3].is_string()));
            all.iter().filter(known).take(MAX_REFUSED).cloned().collect()
        });
        if let Some(add) = obj.get("add") {
            for item in add.as_array().ok_or("add inválido")? {
                d.add.push(stroke(item).ok_or("trazo inválido")?);
            }
        }
        let empty = !d.reset
            && d.add.is_empty()
            && d.del.is_empty()
            && d.order.is_none()
            && d.edit.is_none()
            && d.accepted.is_none()
            && d.view.is_none()
            && d.bg.is_none()
            && d.pdf.is_none()
            && d.page_count.is_none()
            && d.doc.is_none()
            && d.math.is_none()
            && d.formulas.is_none()
            && d.refused.is_none();
        Ok((!empty).then_some(d))
    }
}

fn stroke(item: &Value) -> Option<(i64, Stroke)> {
    let [id, argb, width, points] = item.as_array()?.as_slice() else {
        return None;
    };
    let width = width.as_f64().filter(|w| w.is_finite() && *w >= 0.0)?;
    let points = points
        .as_array()?
        .iter()
        .map(|n| n.as_f64().filter(|x| x.is_finite()))
        .collect::<Option<Vec<f64>>>()?;
    if points.len() < 2 || points.len() % 2 != 0 {
        return None;
    }
    Some((id.as_i64()?, (argb.as_i64()?, width, points)))
}

impl Board {
    /// Al perder el USB se descarta la vista, pero se conserva el permiso para el último trazo.
    pub(super) fn disconnect(&mut self) {
        *self = Self {
            edit: self.edit,
            // Es la misma app la que vuelve: lo que se envíe durante el corte espera en la cola.
            math: self.math,
            formulas: self.formulas.as_ref().map(|_| Vec::new()),
            ..Self::default()
        };
    }

    /// Reset, then delete, then add, then reorder. New strokes without an order go on top.
    pub(super) fn apply(&mut self, d: Delta) {
        self.ready = true;
        if d.reset {
            self.page = d.page;
            self.strokes.clear();
            self.order.clear();
        }
        if !d.del.is_empty() {
            let gone: HashSet<i64> = d.del.into_iter().collect();
            for id in &gone {
                self.strokes.remove(id);
            }
            self.order.retain(|id| !gone.contains(id));
        }
        for (id, s) in d.add {
            if self.strokes.insert(id, s).is_none() {
                self.order.push(id);
            }
        }
        if let Some(order) = d.order {
            let mut seen = HashSet::new();
            let mut next: Vec<i64> = order
                .into_iter()
                .filter(|id| self.strokes.contains_key(id) && seen.insert(*id))
                .collect();
            // A complete order never leaves strokes out; if one is missing it stays on top.
            next.extend(self.order.iter().filter(|id| !seen.contains(id)));
            self.order = next;
        }
        if let Some(edit) = d.edit {
            self.edit = edit;
        }
        if let Some(accepted) = d.accepted {
            self.accepted = accepted;
        }
        if let Some(view) = d.view {
            self.view = Some(view);
        }
        if let Some(p) = d.bg {
            self.receive_part(p);
        }
        if let Some(pdf) = d.pdf {
            self.pdf = pdf;
        }
        if d.doc.is_some() {
            self.doc = d.doc;
        }
        if let Some(formulas) = d.formulas {
            self.formulas = Some(formulas);
        }
        if let Some(refused) = d.refused {
            self.refused = refused;
        }
        if let Some(math) = d.math {
            self.math = math;
        }
        if let Some(n) = d.page_count {
            self.page_count = Some(n);
            // Páginas quitadas en la tablet.
            self.pages.retain(|i, _| *i < n);
        }
    }

    /// Junta los trozos de un fondo; uno nuevo descarta el que estaba a medias.
    fn receive_part(&mut self, p: Part) {
        let fresh = self
            .incoming
            .as_ref()
            .is_none_or(|i| {
                i.id != p.id || i.parts.len() != p.count || i.rect != p.rect || i.kind != p.kind
                    || i.generation != p.generation || i.page != p.page
            });
        if fresh {
            self.incoming = Some(Incoming {
                id: p.id,
                rect: p.rect,
                kind: p.kind,
                generation: p.generation,
                page: p.page,
                parts: vec![None; p.count],
            });
        }
        let incoming = self.incoming.as_mut().expect("just set");
        incoming.parts[p.index] = Some(p.data);
        if incoming.parts.iter().all(Option::is_some) {
            let done = self.incoming.take().expect("present");
            let r = done.rect;
            if let Some(index) = done.page {
                // Una vista nítida sobre esta página puede mostrar lo de antes: fuera.
                self.pictures
                    .retain(|p| p.rect[2] <= r[0] || p.rect[0] >= r[2] || p.rect[3] <= r[1] || p.rect[1] >= r[3]);
                self.pages.insert(index, Picture {
                    id: done.id,
                    rect: r,
                    kind: done.kind,
                    generation: done.generation,
                    data: done.parts.into_iter().flatten().collect(),
                });
                // shortcut: se olvidan las de id más bajo (las más antiguas), no las más lejanas.
                while self.pages.values().map(|p| p.data.len()).sum::<usize>() > PAGE_BUDGET {
                    let oldest = *self.pages.iter().min_by_key(|(_, p)| p.id).expect("not empty").0;
                    self.pages.remove(&oldest);
                }
                return;
            }
            // Lo que el nuevo tapa entero, o de otra generación, ya no hace falta.
            self.pictures.retain(|p| {
                p.generation == done.generation
                    && !(r[0] <= p.rect[0] && r[1] <= p.rect[1] && r[2] >= p.rect[2] && r[3] >= p.rect[3])
            });
            if self.pictures.len() >= MAX_PICTURES {
                self.pictures.remove(0);
            }
            self.pictures.push(Picture {
                id: done.id,
                rect: r,
                kind: done.kind,
                generation: done.generation,
                data: done.parts.into_iter().flatten().collect(),
            });
        }
    }

    /// El fondo completo con ese número, si aún se conserva.
    pub(super) fn picture(&self, id: u64) -> Option<&Picture> {
        self.pictures.iter().chain(self.pages.values()).find(|p| p.id == id)
    }
    /// The v1 shape the browser reads: `{"v":1,"ink":[[argb,width,[x,y,…]],…],"edit","accepted"}`.
    pub(super) fn view(&self) -> Value {
        if !self.ready {
            return Value::Null;
        }
        let ink: Vec<Value> = self
            .order
            .iter()
            .filter_map(|id| self.strokes.get(id))
            .map(|(argb, width, points)| json!([argb, width, points]))
            .collect();
        let mut view = json!({"v":1,"ink":ink,"edit":self.edit,"accepted":self.accepted});
        if let Some(size) = self.page {
            view["page"] = json!(size);
        }
        if let Some(shown) = self.view {
            view["view"] = json!(shown);
        }
        let bgs: Vec<Value> = self
            .pictures
            .iter()
            .map(|p| json!({"id": p.id, "rect": p.rect, "t": p.kind}))
            .collect();
        if let Some(last) = bgs.last() {
            view["bg"] = last.clone();
            view["bgs"] = json!(bgs);
        }
        if self.pdf {
            view["pdf"] = json!(true);
        }
        if let Some(doc) = self.doc {
            view["doc"] = json!(doc);
        }
        if self.math {
            view["math"] = json!(true);
        }
        if let Some(formulas) = &self.formulas {
            view["formulas"] = json!(formulas);
        }
        if !self.refused.is_empty() {
            view["refused"] = json!(self.refused);
        }
        if !self.pages.is_empty() {
            let pages: Vec<Value> =
                self.pages.values().map(|p| json!({"id": p.id, "rect": p.rect, "t": p.kind})).collect();
            view["pages"] = json!(pages);
        }
        if let Some(n) = self.page_count {
            let done = self.pages.len();
            if done < n as usize {
                view["linking"] = json!([done, n]);
            }
        }
        if let Some(i) = &self.incoming {
            let got = i.parts.iter().filter(|p| p.is_some()).count();
            view["loading"] = json!([got, i.parts.len()]);
        }
        view
    }
}
