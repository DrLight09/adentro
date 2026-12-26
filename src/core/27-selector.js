/* En el teléfono las listas de opciones salen como un panel de la app, desde abajo, y no como la ventana del sistema. */
(() => {
  const V = window.Visor;
  const phone = () => document.documentElement.classList.contains('apk') || matchMedia('(pointer: coarse)').matches;
  const titleOf = s => s.getAttribute('aria-label') || s.labels?.[0]?.querySelector('b, span')?.textContent || 'Elige una opción';

  function open(select) {
    const dlg = document.createElement('dialog'), box = document.createElement('div'), title = document.createElement('h3');
    dlg.className = 'sheet';
    title.textContent = titleOf(select);
    dlg.setAttribute('aria-label', title.textContent);
    for (const o of select.options) {
      if (o.hidden) continue;
      const b = Object.assign(document.createElement('button'), { type: 'button', className: 'sheet-opt', textContent: o.text, disabled: o.disabled });
      b.setAttribute('aria-pressed', String(o.selected));
      b.onclick = () => {
        const changed = select.value !== o.value;
        dlg.close();
        if (!changed) return;
        select.value = o.value;
        select.dispatchEvent(new Event('input', { bubbles: true }));
        select.dispatchEvent(new Event('change', { bubbles: true }));
      };
      box.append(b);
    }
    dlg.append(title, box);
    dlg.addEventListener('click', e => { if (e.target === dlg) dlg.close(); });   // tocar fuera cierra
    const done = V.router.openLayer(() => dlg.close());   // y «atrás» del teléfono también
    dlg.addEventListener('close', () => { done(); dlg.remove(); });
    document.body.append(dlg);
    dlg.showModal();
  }

  const target = e => { const s = e.target.closest?.('select'); return s && !s.multiple && !s.disabled && phone() ? s : null; };
  document.addEventListener('mousedown', e => { if (target(e)) e.preventDefault(); }, true);   // evita la ventana del sistema
  document.addEventListener('click', e => { const s = target(e); if (s) { e.preventDefault(); open(s); } }, true);
})();
