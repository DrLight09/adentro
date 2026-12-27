/* Pantalla de exportación: avance → resultado. Va dentro del diálogo del editor y «atrás» la cierra
   (mientras exporta, además cancela). */
import { h, mount } from '../../../shared/dom.js';
import * as fmt from '../../../shared/format.js';
import { background } from '../../../shared/background.js';
import { SIDES, LEVELS } from '../export/quality.js';

export function exportScreen(host, { name, blocks, plan, run, again }) {
  const stop = new AbortController(), body = h('div', { class: 'ed-out-body' });
  const screen = h('section', { class: 'ed-out', 'aria-label': 'Exportar video' }, body);
  let url, task;
  const links = [];
  host.append(screen);
  const close = window.Visor.router.openLayer(() => {
    stop.abort(); task?.done(); screen.remove();
    links.forEach(u => URL.revokeObjectURL(u));
    if (url?.startsWith('blob:')) URL.revokeObjectURL(url);
  });
  const button = (text, onclick, kind = '') => h('button', { type: 'button', class: kind, onclick }, text);

  /* antes de exportar: resolución y calidad, con el peso aproximado; se recuerda lo elegido */
  function choose() {
    let quality = { side: 0, level: 1 };
    try { quality = { ...quality, ...JSON.parse(localStorage.getItem('adentro.calidad')) }; } catch {}
    quality.apart = false;
    const summary = h('p', { role: 'status' });
    const chips = (title, key, list) => {
      const row = h('div', { class: 'ed-chips', role: 'group', 'aria-label': title });
      const draw = () => mount(row, list.map(([text, value]) => h('button', { type: 'button', 'aria-pressed': String(quality[key] === value),
        onclick: () => { quality[key] = value; draw(); estimate(); } }, text)));
      draw();
      return [h('h3', {}, title), row];
    };
    const estimate = () => { const p = plan(quality); summary.textContent = quality.apart
      ? `${blocks} videos, cada uno con su proporción y sin bordes negros · unos ${fmt.size(p.bytes)} en total`
      : `${p.width} × ${p.height} · unos ${fmt.size(p.bytes)}`; };
    mount(body, h('h2', {}, 'Exportar video'), blocks > 1 && chips('Salida', 'apart', [['Un solo video', false], [`Cada bloque por separado (${blocks})`, true]]), chips('Resolución', 'side', SIDES), chips('Calidad', 'level', LEVELS), summary,
      button('Exportar', () => { try { localStorage.setItem('adentro.calidad', JSON.stringify(quality)); } catch {} start(quality); }, 'main'),
      button('Volver', () => close()));
    estimate();
  }

  async function start(quality) {
    const percent = h('b', {}, '0 %'), title = h('h2', {}, 'Exportando tu video'), ring = h('div', { class: 'ed-ring', role: 'progressbar', 'aria-label': 'Exportando' }, percent);
    mount(body, ring, title, h('p', {}, window.AdentroSave ? 'Cuando diga «Exportando» ya puedes salir: sigue sola y te avisa.' : 'No cierres la pestaña.'), button('Cancelar', () => close()));
    window.Visor.awake('editor-export', true);   // si se apaga la pantalla, la codificación se frena
    task = background('Exportando tu video', '0 %');
    try {
      const made = await run({ signal: stop.signal, quality,
        /* handed: el servicio nativo ya tiene su propia notificación */
        phase: (text, handed) => { title.textContent = text; if (handed) task.done(); },
        progress: p => {
        const n = Math.round(p * 100);
        percent.textContent = n + ' %'; task.update(n + ' %'); ring.style.setProperty('--p', n); ring.setAttribute('aria-valuenow', n);
      } });
      if (stop.signal.aborted) return;
      /* en el APK se guarda solo, antes de soltar el servicio: si la persona no está, el video ya quedó */
      let where = made.where || '', failed = '';
      if (!where && !made.list && window.AdentroSave) {
        task.update('Guardando…');
        try { where = await window.AdentroSave.store(made.blob, name); }
        catch (e) { console.error(e); failed = e.message || String(e); }
      }
      task.done(where ? 'Guardado en ' + where : failed ? 'No se pudo guardar. Abre la app para reintentar.' : 'Abre la app para guardarlo.', 'Tu video está listo');
      if (!stop.signal.aborted) done(made, where, failed);
    } catch (e) {
      if (!stop.signal.aborted) {
        task.done('Abre la app para ver qué pasó.', 'No se pudo exportar');
        console.error(e);
        mount(body, h('h2', {}, 'No se pudo exportar'), h('p', {}, e.message), button('Volver al editor', () => close(), 'main'));
      }
    } finally { window.Visor.awake('editor-export', false); }
  }

  function several(made, where) {
    const urls = (made.list || []).map(m => URL.createObjectURL(m.blob));
    links.push(...urls);
    const anchors = urls.map((href, i) => h('a', { href, download: made.list[i].name },
      `Guardar video ${i + 1} · ${made.list[i].width} × ${made.list[i].height} · ${fmt.size(made.list[i].blob.size)}`));
    mount(body, h('h2', {}, `¡Listo! ${made.list?.length || made.count} videos`),
      where && where.split('\n').map(place => h('p', { class: 'ed-saved' }, '✓ Guardado en ' + place)),
      anchors,
      h('div', { class: 'ed-out-row' }, button('Seguir editando', () => close()), button('Editar otro video', again)),
      anchors.length > 0 && h('small', {}, 'Guárdalos antes de cerrar esta pantalla.'));
  }

  function done(made, where, failed) {
    if (made.list || made.count) return several(made, where);
    url = made.url || URL.createObjectURL(made.blob);
    mount(body, h('h2', {}, '¡Listo!'),
      h('video', { src: url, controls: true, playsInline: true, preload: 'auto' }),
      h('p', {}, `${made.width} × ${made.height} · ${fmt.size(made.size ?? made.blob.size)}` + (made.reduced ? ' · se redujo: este teléfono no admite el tamaño completo' : '')),
      where ? h('p', { class: 'ed-saved' }, '✓ Guardado en ' + where) : failed && h('p', {}, 'No se pudo guardar: ' + failed),
      made.url && button('Compartir', e => window.Capacitor.Plugins.Adentro.shareExport({ name })
        .catch(err => { e.target.textContent = err.message || 'No pude compartir'; }), 'main'),
      !where && h('a', { class: 'main', href: url, download: name }, 'Guardar video'),
      h('div', { class: 'ed-out-row' }, button('Seguir editando', () => close()), button('Editar otro video', again)),
      !where && h('small', {}, 'Guárdalo antes de cerrar esta pantalla.'));
  }
  choose();
}
