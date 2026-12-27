/* Único dueño de las notificaciones de trabajo largo (análisis, exportación). En el APK un solo servicio en
   primer plano mantiene la app viva mientras quede alguna tarea; así una no apaga la de otra. */
const tasks = new Set();
let queue = Promise.resolve(), running = false, last = 0, next = 10;
const later = fn => { queue = queue.then(fn).catch(e => console.warn('[notificación]', e)); };
const plugins = () => window.Capacitor?.isNativePlatform?.() ? window.Capacitor.Plugins : null;

function sync(force) {
  if (!force && Date.now() - last < 1000) return;
  last = Date.now();
  later(async () => {
    const service = plugins()?.ForegroundService, task = [...tasks].at(-1);
    if (!service) return;
    if (!task) { if (running) { running = false; await service.stopForegroundService(); } return; }
    const options = { id: 1, title: task.title, body: task.body, smallIcon: 'ic_stat_adentro', silent: true };
    if (running) return service.updateForegroundService(options);
    await service.requestPermissions();
    await service.startForegroundService(options);
    running = true;
  });
}
/* aviso final, solo si la persona no está mirando la app */
async function tell(title, body) {
  if (!document.hidden) return;
  const local = plugins()?.LocalNotifications;
  if (local) return local.schedule({ notifications: [{ id: next++, title, body, smallIcon: 'ic_stat_adentro' }] });
  if (window.Notification?.permission !== 'granted') return;
  const reg = await navigator.serviceWorker?.getRegistration();
  await reg?.showNotification(title, { body, icon: 'icons/icon-192.png' });
}

export function background(title, body = '') {
  const task = { title, body };
  tasks.add(task);
  if (!plugins() && window.Notification?.permission === 'default') Notification.requestPermission();
  sync(true);
  return {
    update(text) { task.body = text; sync(); },
    /* sin mensaje = cancelada: se quita sin avisar */
    done(message, heading = 'Adentro') {
      if (!tasks.delete(task)) return;
      sync(true);
      if (message) later(() => tell(heading, message));
    },
  };
}
