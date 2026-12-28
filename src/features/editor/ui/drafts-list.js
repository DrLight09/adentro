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
      if (kind === 'draft') return await resume(it, send);
      return await V.projects.open(it, 'replace');
    }
    if (action === 'delete') await (kind === 'draft' ? D.remove(id) : V.projects.remove(id));
    if (action === 'rename') await (kind === 'draft' ? D.put({ ...it, name: value }) : V.projects.rename(it, value));
    if (action === 'copy') await D.put({ ...it, id: crypto.randomUUID(), name: it.name + ' (copia)', updated: Date.now() });
    await send();
  } catch (e) { console.error(e); await plugin.projects({ items: [], error: e.message || String(e) }); }
}
