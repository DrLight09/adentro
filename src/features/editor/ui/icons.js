/* Iconos del editor: trazos de 24×24, nunca caracteres del teclado. */
const PATHS = {
  crop: 'M6 2v16h16M2 6h16v16', check: 'M5 12l5 5 9-10',
  back: 'M19 12H5M11 6l-6 6 6 6', undo: 'M9 14L4 9l5-5M4 9h10a6 6 0 0 1 0 12h-3', redo: 'M15 14l5-5-5-5M20 9H10a6 6 0 0 0 0 12h3',
  play: 'M8 5l11 7-11 7z', pause: 'M8 5v14M16 5v14', prev: 'M6 6v12M19 6l-9 6 9 6z', next: 'M18 6v12M5 6l9 6-9 6z',
  zoomin: 'M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-4-4M8 11h6M11 8v6', zoomout: 'M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-4-4M8 11h6',
  cut: 'M6 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM8 8l12 10M8 16L20 6',
  speed: 'M4 18a9 9 0 1 1 16 0M12 14l4-5', format: 'M4 9V5h4M16 5h4v4M20 15v4h-4M8 19H4v-4M8 9h8v6H8z',
  turn: 'M20 11a8 8 0 1 0-2 6M20 4v7h-7', flip: 'M12 3v18M9 7l-6 10h6zM15 7l6 10h-6z', add: 'M12 5v14M5 12h14',
  sound: 'M4 9h4l5-4v14l-5-4H4zM16 9a4 4 0 0 1 0 6', split: 'M12 3v18M8 7H4v10h4M16 7h4v10h-4',
  trash: 'M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13', left: 'M20 12H5M11 6l-6 6 6 6', right: 'M4 12h15M13 6l6 6-6 6',
};
export const svg = name => `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${PATHS[name]}"/></svg>`;
