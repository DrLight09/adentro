/* Progreso del análisis en una notificación. */
import { state, subscribe } from './library.js';
import { background } from '../../shared/background.js';

export function startNotices() {
  let task = null;
  subscribe(() => {
    const body = state.progress || 'Analizando tus archivos…';
    if (state.busy) (task ||= background('Adentro está analizando', body)).update(body);
    else if (task) { task.done(state.error || 'Análisis terminado. Toca para ver el resultado.'); task = null; }
  });
}
