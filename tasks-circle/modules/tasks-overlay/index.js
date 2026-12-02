import { Platform } from 'react-native';
import { requireNativeModule } from 'expo-modules-core';

// ---- Android: the real floating circle (native Kotlin module) ----
let Native = null;
let lastError = '';
if (Platform.OS === 'android') {
  try { Native = requireNativeModule('TasksOverlay'); } catch (e) { lastError = 'Native module not found: ' + (e && e.message ? e.message : e); }
}
// Every native call is wrapped so a native error shows on screen instead of closing the app.
const safe = (fn, fallback) => {
  try { return fn(); } catch (e) { lastError = (e && e.message) ? e.message : String(e); return fallback; }
};

// ---- Browser preview: no floating circle on the web, so just keep the list in localStorage ----
const get = (k, d) => { try { const v = window.localStorage.getItem('tasks_' + k); return v === null ? d : v; } catch (e) { return d; } };
const set = (k, v) => { try { window.localStorage.setItem('tasks_' + k, v); } catch (e) { /* ignore */ } };
const webTasks = () => { try { const a = JSON.parse(get('list', '[]')); return Array.isArray(a) ? a : []; } catch (e) { return []; } };

// ---- priority: urgent (and due) first, then tasks whose day has come, then the rest (undated / future) ----
const pad2 = (n) => String(n).padStart(2, '0');
const todayKey = () => { const d = new Date(); return d.getFullYear() + '-' + pad2(d.getMonth() + 1) + '-' + pad2(d.getDate()); };
const nowKey = () => { const d = new Date(); return pad2(d.getHours()) + ':' + pad2(d.getMinutes()); };
// A task waits for its date, and for its time (on its date, or today when it has no date).
const started = (t, today, now) => {
  const td = today || todayKey();
  const nw = now || nowKey();
  if (t.date && t.date !== td) return t.date < td;
  return !t.time || t.time <= nw;
};
const rank = (t, today, now) => {
  const td = today || todayKey();
  const ready = started(t, td, now);
  if (t.urgent && ready) return 0;
  if (t.date && ready) return 1;
  return 2;
};
const sortTasks = (list) => {
  const td = todayKey();
  const nw = nowKey();
  return list
    .map((t, i) => ({ t, i, r: rank(t, td, nw) }))
    .sort((a, b) => a.r - b.r || a.i - b.i)
    .map((x) => x.t);
};

const web = {
  supported: true,
  error: () => '',
  canDrawOverlays: () => true,
  requestOverlayPermission: () => {},
  start: () => { set('enabled', '1'); return true; },
  stop: () => set('enabled', '0'),
  isEnabled: () => get('enabled', '0') === '1',
  isRunning: () => get('enabled', '0') === '1',
  rank,
  started,
  getTasks: () => sortTasks(webTasks()),
  addTask: (text, date, urgent, time) => {
    const now = Date.now();
    set('list', JSON.stringify([...webTasks(), { id: now.toString(36) + Math.random().toString(36).slice(2, 6), text, date: date || '', time: time || '', urgent: !!urgent, ts: now }]));
  },
  deleteTask: (id) => set('list', JSON.stringify(webTasks().filter((t) => t.id !== id))),
  swapTasks: (a, b) => {
    const l = webTasks();
    const i = l.findIndex((t) => t.id === a);
    const j = l.findIndex((t) => t.id === b);
    if (i < 0 || j < 0) return;
    [l[i], l[j]] = [l[j], l[i]];
    set('list', JSON.stringify(l));
  },
  clearTasks: () => set('list', '[]'),
};

const android = {
  supported: !!Native,
  error: () => lastError,
  canDrawOverlays: () => safe(() => Native.canDrawOverlays(), false),
  requestOverlayPermission: () => safe(() => Native.requestOverlayPermission(), undefined),
  /** Starts the floating circle. Returns false if the overlay permission is missing. */
  start: () => safe(() => Native.start(), false),
  stop: () => safe(() => Native.stop(), undefined),
  isEnabled: () => safe(() => Native.isEnabled(), false),
  isRunning: () => safe(() => Native.isRunning(), false),
  rank,
  started,
  /** The to-do list, most important first: [{ id, text, date (yyyy-MM-dd or ""), urgent, ts }] */
  getTasks: () => safe(() => { const a = JSON.parse(Native.getTasks()); return Array.isArray(a) ? sortTasks(a) : []; }, []),
  addTask: (text, date, urgent, time) => safe(() => Native.addTask(text, date || '', !!urgent, time || ''), undefined),
  deleteTask: (id) => safe(() => Native.deleteTask(id), undefined),
  /** Swaps the positions of two tasks (used to move a task up or down). */
  swapTasks: (a, b) => safe(() => Native.swapTasks(a, b), undefined),
  clearTasks: () => safe(() => Native.clearTasks(), undefined),
};

export default Platform.OS === 'web' ? web : android;
