import { h, mount } from '../../../shared/dom.js';
import * as D from '../project/drafts.js';

/* la sección «Videos» de Proyectos; `resume` abre el editor y avisa al cerrarse */
export function draftsSection(resume) {
  const box = h('section', { class: 'ed-drafts' });
  const button = (text, fn) => h('button', { type: 'button', class: 'btn sm', onclick: fn }, text);
  async function fill() {
    const all = await D.list();
    mount(box, h('h3', {}, 'Videos en edición'),
      all.length ? null : h('p', {}, 'Lo que edites aparecerá aquí para seguir donde lo dejaste.'),
      ...all.map(d => h('article', {},
        h('button', { type: 'button', class: 'ed-thumb', 'aria-label': 'Abrir ' + d.name, onclick: () => resume(d, fill) },
          d.thumb ? h('img', { src: d.thumb, alt: '' }) : null),
        h('div', {},
          h('input', { value: d.name, 'aria-label': 'Nombre', onchange: e => D.put(Object.assign(d, { name: e.target.value.trim() || d.name })) }),
          h('small', {}, `${Math.round(d.length)} s · ${new Date(d.updated).toLocaleString('es')}`),
          button('Seguir', () => resume(d, fill)),
          button('Duplicar', async () => { await D.put({ ...d, id: crypto.randomUUID(), name: d.name + ' (copia)', updated: Date.now() }); fill(); }),
          button('Borrar', async () => { if (await window.Visor.ui.confirm(`¿Borrar el borrador «${d.name}»? El video original no se toca.`)) { await D.remove(d.id); fill(); } })))));
  }
  fill().catch(e => mount(box, 'No pude leer los borradores: ' + e.message));
  return box;
}

/* Proyectos en el APK: la pantalla es nativa y la web solo guarda los datos.
   Sin argumentos envía la lista; con ellos ejecuta lo pedido y la vuelve a enviar. */
export async function nativeProjects(resume, action, kind, id, value) {
  const V = window.Visor, plugin = window.Capacitor.Plugins.Adentro;
  const send = async () => {
    const drafts = await D.list(), saved = (await V.projects.list()).filter(r => !r.auto).sort((a, b) => b.updated - a.updated);
    const when = t => new Date(t).toLocaleString('es', { dateStyle: 'medium', timeStyle: 'short' });
    await plugin.projects({ items: [
      ...drafts.map(d => ({ kind: 'draft', id: d.id, name: d.name, thumb: d.thumb || '', sub: `Video · ${Math.round(d.length)} s · ${when(d.updated)}` })),
      ...saved.map(r => ({ kind: 'saved', id: r.id, name: r.name, thumb: '', sub: `${r.items.length} archivos · ${when(r.updated)}` })),
    ] });
  };
  try {
    if (!action) {
      V.router.closeFrom(5);
      [...document.querySelectorAll('dialog[open]')].reverse().forEach(d => d.close());
      return await send();
    }
    const list = kind === 'draft' ? await D.list() : await V.projects.list(), it = list.find(x => x.id === id);
    if (!it) return await send();
    if (action === 'open') {
      /* además de confirmar, este toque autoriza a recuperar los archivos del teléfono */
      const ok = kind === 'draft' ? 'Continuar editando' : 'Abrir proyecto';
      if (!await V.ui.confirm(`«${it.name}»`, { ok })) return await send();
      if (kind === 'draft') return await resume(it, send);
      if (await V.projects.open(it, 'replace') === false) return await send();
      return await offer(V.workspace.entries);
    }
    if (action === 'delete') await (kind === 'draft' ? D.remove(id) : V.projects.remove(id));
    if (action === 'rename') await (kind === 'draft' ? D.put({ ...it, name: value }) : V.projects.rename(it, value));
    if (action === 'copy') await D.put({ ...it, id: crypto.randomUUID(), name: it.name + ' (copia)', updated: Date.now() });
    await send();
  } catch (e) { console.error(e); await plugin.projects({ items: [], error: e.message || String(e) }); }
}

const plugin = () => window.Capacitor?.Plugins?.Adentro;
/* Las acciones que sirven para estos archivos, elegidas en una hoja nativa */
export async function offer(entries) {
  const list = window.Visor.actions.forSelection(entries);
  window.__offer = { entries, list };
  await plugin().tools({ title: entries.length === 1 ? entries[0].file.name : `${entries.length} archivos`,
    actions: list.map(a => ({ id: a.id, label: a.label })) });
}
/* kind: tipo de archivo que se pide; 'run' ejecuta la acción elegida en la hoja */
export async function nativeTools(action, value) {
  const V = window.Visor;
  if (action === 'run') {
    const { entries, list } = window.__offer, a = list.find(x => x.id === value);
    document.body.classList.add('tray-hidden');
    return V.shell.pick(a, entries);
  }
  /* el toque en este botón es lo que permite abrir el selector de Android */
  if (!await V.ui.confirm('Elige uno o varios archivos.', { ok: 'Elegir archivos' })) return plugin().tools({});
  const input = Object.assign(document.createElement('input'), { type: 'file', multiple: true, accept: value });
  input.oncancel = () => plugin().tools({});
  input.onchange = () => offer(V.workspace.add([...input.files]));
  input.click();
}
