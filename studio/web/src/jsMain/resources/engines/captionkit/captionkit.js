/**
 * captionkit.js — motor de subtítulos quemados, determinista, para videos
 * verticales faceless. Karaoke palabra por palabra sincronizado a la voz,
 * con safe zones de TikTok/Reels/Shorts y presets tipográficos M3.
 *
 * Reglas del motor (las mismas de cuelib):
 *  - seek(t) escribe estado ABSOLUTO: nada de CSS animations/transitions,
 *    ni requestAnimationFrame, ni reloj de pared. Mismo t -> mismo frame.
 *  - Colores: SOLO var(--md-sys-color-*) + color-mix() sobre tokens. Cero hex.
 *  - Escalado: .ck-stage es un container (container-type:size); todo en cqw.
 *
 * Script CLASICO (sin módulos ES): abre por file://. En Node: module.exports
 * (lo usan el exportador ASS/SRT y los tests para la matemática de tiempos).
 *
 * API:
 *   CaptionKit.buildTrack({ lines, config })  -> track con timings por palabra
 *   CaptionKit.createStage({ container, aspect, config })
 *        .load(track) -> renderiza grupos ocultos
 *        .seek(t)     -> estado absoluto en t (segundos)
 *   CaptionKit.PRESETS / CaptionKit.VERSION
 */
(function (root, factory) {
  var CK = factory(root);
  root.CaptionKit = CK;
  if (typeof module !== 'undefined' && module.exports) module.exports = CK;
})(typeof window !== 'undefined' ? window : globalThis, function (root) {
  'use strict';

  var VERSION = '0.1.0';

  /* ============================================================ *
   * 1) PRESETS — bundles de configuración tipográfica (M3 tokens).
   * ============================================================ */

  var PRESETS = {
    /* Anton condensada, mayúsculas, relleno que barre palabra a palabra.
       El preset "TikTok clásico" de impacto. */
    'slam': {
      label: 'Slam (impacto)',
      font: 'var(--md-ref-typeface-brand)',
      weight: 400,
      size: 7.4,          /* cqw */
      lineHeight: 1.04,
      tracking: '0.01em',
      uppercase: true,
      mode: 'fill',
      shadow: 0.55,       /* fuerza del shadow con token shadow */
      maxWords: 3,
      maxPerLine: 2
    },
    /* Inter ExtraBold con pop físico por palabra (spring pop). */
    'karaoke-pop': {
      label: 'Karaoke pop',
      font: 'var(--md-ref-typeface-plain)',
      weight: 800,
      size: 5.6,
      lineHeight: 1.18,
      tracking: '-0.005em',
      uppercase: false,
      mode: 'pop',
      shadow: 0.45,
      maxWords: 4,
      maxPerLine: 2
    },
    /* Inter Medium calmo, palabras que aparecen y se quedan. */
    'clean': {
      label: 'Limpio',
      font: 'var(--md-ref-typeface-plain)',
      weight: 500,
      size: 4.6,
      lineHeight: 1.35,
      tracking: '0em',
      uppercase: false,
      mode: 'reveal',
      shadow: 0.4,
      maxWords: 6,
      maxPerLine: 3
    },
    /* Anton con stroke y relleno transparente: caption "de broadcaster",
       legible sobre cualquier b-roll. */
    'outline': {
      label: 'Outline',
      font: 'var(--md-ref-typeface-brand)',
      weight: 400,
      size: 7.0,
      lineHeight: 1.06,
      tracking: '0.02em',
      uppercase: true,
      mode: 'fill',
      stroke: 0.16,       /* cqw del contorno */
      shadow: 0.35,
      maxWords: 3,
      maxPerLine: 2
    },
    /* Palabras dentro de una píldora container: caption de UI, calma. */
    'chip': {
      label: 'Píldora',
      font: 'var(--md-ref-typeface-plain)',
      weight: 600,
      size: 4.2,
      lineHeight: 1.3,
      tracking: '0em',
      uppercase: false,
      mode: 'block',
      pill: true,
      shadow: 0.0,
      maxWords: 5,
      maxPerLine: 3
    }
  };

  var MODES = ['fill', 'pop', 'bounce', 'block', 'reveal'];

  /* Safe zones (fracciones del alto/ancho del frame). La fila de UI de
     TikTok ocupa ~18% inferior y el rail derecho ~12%; el top ~8%. */
  var SAFE = { top: 0.08, right: 0.12, bottom: 0.18 };

  var POS = {
    bottom: { bottom: 0.20, top: null },   /* encima de la zona de UI */
    mid: { bottom: null, top: 0.34 },
    top: { bottom: null, top: 0.12 }
  };

  /* Pausas de puntuación (s): el silencio DESPUÉS de la palabra. */
  var PAUSE = {
    ',': 0.16, ';': 0.18, ':': 0.18,
    '.': 0.28, '!': 0.28, '?': 0.30, '…': 0.30
  };

  /* ============================================================ *
   * 2) TRACK BUILDER — texto + ventana por línea -> timings por palabra.
   *    Peso de palabra = longitud en caracteres, pausa de puntuación
   *    descontada del tiempo hablado de la línea. Determinista.
   * ============================================================ */

  /* *palabra* = acento, con puntuación pegada admitida: *motivación*. */
  var ACCENT_RE = /^\*([^*]+)\*([.,;:!?…]*)$/;

  function parseTok(tok) {
    var m = ACCENT_RE.exec(tok);
    if (m) {
      var text = m[1] + m[2];
      return { text: text, accent: true, last: text.slice(-1) };
    }
    var clean = tok.replace(/\*/g, '');
    return { text: clean, accent: false, last: clean.slice(-1) };
  }

  function tokenize(text) {
    /* Separa por espacios conservando puntuación pegada. */
    var raw = String(text).trim().split(/\s+/).filter(function (w) { return w.length > 0; });
    var words = [];
    for (var i = 0; i < raw.length; i++) words.push(parseTok(raw[i]));
    return words;
  }

  function isPause(ch) { return Object.prototype.hasOwnProperty.call(PAUSE, ch); }

  function timeWords(words, tIn, tOut) {
    var dur = Math.max(0.2, tOut - tIn);
    var pauseTotal = 0;
    var weightTotal = 0;
    var i;
    for (i = 0; i < words.length; i++) {
      weightTotal += words[i].text.length;
      if (isPause(words[i].last)) pauseTotal += PAUSE[words[i].last];
    }
    if (weightTotal === 0) weightTotal = 1;
    var spoken = Math.max(0.15, dur - Math.min(pauseTotal, dur * 0.35));
    var t = tIn;
    for (i = 0; i < words.length; i++) {
      var w = words[i];
      var wd = spoken * (w.text.length / weightTotal);
      w.tIn = t;
      w.tOut = t + wd;                    /* ventana hablada (karaoke) */
      t = w.tOut + (isPause(w.last) ? PAUSE[w.last] : 0);
    }
    /* recolocar para que la línea termine exactamente en tOut */
    var drift = tOut - t;
    for (i = 0; i < words.length; i++) {
      var w2 = words[i];
      w2.tIn += drift * (i / words.length);
      w2.tOut += drift * ((i + 1) / words.length);
    }
    return words;
  }

  /**
   * buildTrack({ lines, config }) -> track
   *   lines: [{ text, tIn, tOut }]   o   [{ words: [{text, tIn, tOut}] }]
   *   config: overrides sobre el preset (preset, mode, size, pos, ...)
   * Marca de acento en el texto: *palabra* se renderiza en tertiary.
   */
  function buildTrack(spec) {
    if (!spec || !Array.isArray(spec.lines) || spec.lines.length === 0) {
      throw new Error('[CaptionKit] buildTrack requiere lines (array no vacío)');
    }
    var presetName = (spec.config && spec.config.preset) || 'karaoke-pop';
    if (!PRESETS[presetName]) throw new Error('[CaptionKit] preset desconocido: ' + presetName);

    var cfg = mergeConfig(presetName, spec.config || {});

    var words = [];
    for (var i = 0; i < spec.lines.length; i++) {
      var line = spec.lines[i];
      var lw;
      if (Array.isArray(line.words) && line.words.length > 0) {
        lw = [];
        for (var j = 0; j < line.words.length; j++) {
          var wj = line.words[j];
          var pt = parseTok(String(wj.text));
          lw.push({
            text: pt.text, accent: pt.accent, last: pt.last,
            tIn: wj.tIn, tOut: wj.tOut
          });
        }
      } else {
        lw = timeWords(tokenize(line.text), line.tIn, line.tOut);
      }
      for (var k = 0; k < lw.length; k++) words.push(lw[k]);
    }
    if (words.length === 0) throw new Error('[CaptionKit] el track no tiene palabras');

    var groups = groupWords(words, cfg.maxWords, cfg.hold);
    return { config: cfg, words: words, groups: groups, duration: groups[groups.length - 1].tOut };
  }

  function mergeConfig(presetName, over) {
    var p = PRESETS[presetName];
    return {
      preset: presetName,
      mode: over.mode || p.mode,
      font: p.font,
      weight: p.weight,
      size: over.size != null ? over.size : p.size,          /* cqw */
      lineHeight: p.lineHeight,
      tracking: p.tracking,
      uppercase: over.uppercase != null ? over.uppercase : p.uppercase,
      maxWords: over.maxWords != null ? over.maxWords : p.maxWords,
      maxPerLine: over.maxPerLine != null ? over.maxPerLine : p.maxPerLine,
      pos: over.pos || 'bottom',                              /* bottom | mid | top */
      insetX: over.insetX != null ? over.insetX : 0.06,       /* fracción del ancho */
      hold: over.hold != null ? over.hold : 0.42,             /* seg tras la última palabra */
      inDur: over.inDur != null ? over.inDur : 0.16,
      outDur: over.outDur != null ? over.outDur : 0.12,
      popDur: over.popDur != null ? over.popDur : 0.28,
      sizeScale: over.sizeScale != null ? over.sizeScale : 1,
      shadow: over.shadow != null ? over.shadow : (p.shadow != null ? p.shadow : 0.4),
      stroke: p.stroke != null ? p.stroke : 0,
      pill: !!p.pill
    };
  }

  function groupWords(words, maxWords, hold) {
    var groups = [];
    for (var i = 0; i < words.length; i += maxWords) {
      var slice = words.slice(i, i + maxWords);
      var last = slice[slice.length - 1];
      groups.push({
        words: slice,
        tIn: slice[0].tIn,
        tOut: last.tOut + hold,
        spokenEnd: last.tOut
      });
    }
    /* hold acotado por el inicio del grupo siguiente (no tapar) */
    for (var g = 0; g < groups.length - 1; g++) {
      groups[g].tOut = Math.min(groups[g].tOut, groups[g + 1].tIn);
    }
    return groups;
  }

  /* ============================================================ *
   * 3) MOTION — springs en forma cerrada (misma matemática que
   *    cuelib/ease.js y m3kit; autocontenida para no exigir cuelib).
   * ============================================================ */

  function springFn(zeta, f) {
    var wn = 2 * Math.PI * f;
    if (zeta >= 1) {
      return function (t) {
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        var k = wn * t;
        return 1 - Math.exp(-k) * (1 + k);
      };
    }
    var wd = wn * Math.sqrt(1 - zeta * zeta);
    return function (t) {
      if (t <= 0) return 0;
      if (t >= 1) return 1;
      var k = wn * t;
      return 1 - Math.exp(-zeta * k) * (Math.cos(wd * t) + (zeta * wn / wd) * Math.sin(wd * t));
    };
  }

  var springPop = springFn(0.62, 1.9);   /* ~8.4% overshoot */
  var springSnap = springFn(0.80, 2.8);  /* ~1.5% overshoot */

  function emphDecel(p) {
    /* cubic-bezier(0.05, 0.7, 0.1, 1) — Newton-Raphson + bisección */
    if (p <= 0) return 0;
    if (p >= 1) return 1;
    var x1 = 0.05, y1 = 0.7, x2 = 0.1, y2 = 1;
    function A(a1, a2) { return 1.0 - 3.0 * a2 + 3.0 * a1; }
    function B(a1, a2) { return 3.0 * a2 - 6.0 * a1; }
    function C(a1) { return 3.0 * a1; }
    function bez(t, a1, a2) { return ((A(a1, a2) * t + B(a1, a2)) * t + C(a1)) * t; }
    function slope(t, a1, a2) { return 3 * A(a1, a2) * t * t + 2 * B(a1, a2) * t + C(a1); }
    var t = p, i, s, d;
    for (i = 0; i < 8; i++) {
      s = bez(t, x1, x2) - p;
      if (Math.abs(s) < 1e-6) return bez(t, y1, y2);
      d = slope(t, x1, x2);
      if (Math.abs(d) < 1e-7) break;
      t -= s / d;
    }
    var lo = 0, hi = 1; t = p;
    for (i = 0; i < 24; i++) {
      s = bez(t, x1, x2) - p;
      if (Math.abs(s) < 1e-6) break;
      if (s > 0) hi = t; else lo = t;
      t = (lo + hi) / 2;
    }
    return bez(t, y1, y2);
  }

  function clamp01(v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

  /* ============================================================ *
   * 4) CSS — inyección idempotente. Todo var(--md-sys-color-*).
   * ============================================================ */

  var CK_CSS = [
    '/* captionkit — subtítulos deterministas. Solo tokens M3. */',
    '.ck-stage { position: relative; overflow: hidden; container-type: size;',
    '  background: var(--md-sys-color-surface);',
    '  font-family: var(--md-ref-typeface-plain, system-ui, sans-serif); }',
    '.ck-stage * { margin: 0; padding: 0; box-sizing: border-box; }',
    '.ck-captions { position: absolute; display: flex; flex-direction: column;',
    '  align-items: center; text-align: center; }',
    '.ck-group { display: none; flex-direction: column; align-items: center;',
    '  text-align: center; will-change: transform, opacity; }',
    '.ck-line { display: flex; flex-wrap: nowrap; justify-content: center;',
    '  align-items: baseline; white-space: nowrap; }',
    '.ck-word { display: inline-block; will-change: transform, opacity;',
    '  transform-origin: 50% 80%;',
    '  color: color-mix(in oklab, var(--md-sys-color-on-surface) 38%, transparent); }',
    '.ck-word + .ck-word { margin-left: 0.24em; }'
  ].join('\n');

  var stylesInjected = false;
  function injectStyles() {
    if (stylesInjected || typeof document === 'undefined') return false;
    var id = 'captionkit';
    var s = document.getElementById(id);
    if (!s) {
      s = document.createElement('style');
      s.id = id;
      document.head.appendChild(s);
    }
    s.textContent = CK_CSS;
    stylesInjected = true;
    return true;
  }

  /* ============================================================ *
   * 5) RENDERER
   * ============================================================ */

  function el(tag, cls) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    return e;
  }

  /* Corta en líneas por conteo con balance por caracteres (sin medir DOM):
     greedy que minimiza el largo máximo de línea. Determinista. */
  function layoutLines(words, maxPerLine) {
    if (words.length <= maxPerLine) return [words.slice()];
    var nLines = Math.ceil(words.length / maxPerLine);
    var base = Math.floor(words.length / nLines);
    var extra = words.length % nLines;
    var lines = [];
    var idx = 0;
    for (var i = 0; i < nLines; i++) {
      var n = base + (i < extra ? 1 : 0);
      lines.push(words.slice(idx, idx + n));
      idx += n;
    }
    return lines;
  }

  /**
   * createStage({ container, aspect, config }) -> stage
   *   aspect: '9:16' | '1:1' | '16:9' (CSS aspect-ratio de la caja)
   */
  function createStage(opts) {
    opts = opts || {};
    injectStyles();
    var rootEl = el('div', 'ck-stage');
    rootEl.setAttribute('data-ck', '1');
    if (opts.aspect) {
      var ar = opts.aspect === '9:16' ? '9 / 16' : (opts.aspect === '1:1' ? '1 / 1' : '16 / 9');
      rootEl.style.aspectRatio = ar;
    }
    if (opts.width) rootEl.style.width = opts.width;
    var cap = el('div', 'ck-captions');
    rootEl.appendChild(cap);
    (opts.container || document.body).appendChild(rootEl);

    var cfg = null;
    var groups = [];
    var track = null;
    var built = false;

    function applyPosition() {
      var p = POS[cfg.pos] || POS.bottom;
      if (p.bottom != null) { cap.style.top = 'auto'; cap.style.bottom = (p.bottom * 100) + '%'; }
      else { cap.style.bottom = 'auto'; cap.style.top = (p.top * 100) + '%'; }
      cap.style.left = (cfg.insetX * 100) + '%';
      cap.style.width = ((1 - 2 * cfg.insetX) * 100) + '%';
      rootEl.style.setProperty('--ck-size', (cfg.size * cfg.sizeScale).toFixed(2) + 'cqw');
      rootEl.style.setProperty('--ck-lh', String(cfg.lineHeight));
      rootEl.style.setProperty('--ck-track', cfg.tracking);
      rootEl.style.setProperty('--ck-shadow', String(cfg.shadow));
      rootEl.style.setProperty('--ck-stroke', cfg.stroke ? cfg.stroke.toFixed(2) + 'cqw' : '0');
    }

    function applyTypography() {
      cap.style.fontFamily = cfg.font;
      cap.style.fontWeight = String(cfg.weight);
      cap.style.fontSize = 'var(--ck-size)';
      cap.style.lineHeight = 'var(--ck-lh)';
      cap.style.letterSpacing = 'var(--ck-track)';
      cap.style.textTransform = cfg.uppercase ? 'uppercase' : 'none';
      if (cfg.stroke > 0) {
        cap.style.webkitTextStrokeWidth = 'var(--ck-stroke)';
        cap.style.webkitTextStrokeColor = 'var(--md-sys-color-on-surface)';
        cap.style.color = 'transparent';
      } else {
        cap.style.webkitTextStrokeWidth = '0';
        cap.style.color = '';
      }
      if (cfg.shadow > 0) {
        cap.style.textShadow = '0 0.06em 0.14em color-mix(in oklab, var(--md-sys-color-shadow) ' +
          Math.round(cfg.shadow * 100) + '%, transparent)';
      } else {
        cap.style.textShadow = 'none';
      }
    }

    function buildGroupDom(group) {
      var gEl = el('div', 'ck-group');
      var lines = layoutLines(group.words, cfg.maxPerLine);
      for (var li = 0; li < lines.length; li++) {
        var row = el('div', 'ck-line');
        for (var wi = 0; wi < lines[li].length; wi++) {
          var w = lines[li][wi];
          var span = el('span', 'ck-word');
          span.textContent = w.text;
          row.appendChild(span);
        }
        gEl.appendChild(row);
      }
      gEl._group = group;
      cap.appendChild(gEl);
      return gEl;
    }

    function spansOf(dom) {
      if (!dom._spans) {
        dom._spans = [];
        for (var r = 0; r < dom.children.length; r++) {
          var row = dom.children[r];
          for (var c = 0; c < row.children.length; c++) dom._spans.push(row.children[c]);
        }
      }
      return dom._spans;
    }

    /* Escribe el estado ABSOLUTO de una palabra según el modo. */
    function seekWord(span, w, t) {
      var mode = cfg.mode;
      var popWin = Math.max(0.02, Math.min(cfg.popDur, (w.tOut - w.tIn) + cfg.popDur * 0.4));
      var u = clamp01((t - w.tIn) / popWin);
      var spoken = t >= w.tIn && t < w.tOut;
      var done = t >= w.tOut;

      var color = 'color-mix(in oklab, var(--md-sys-color-on-surface) 38%, transparent)';
      var op = '0.35';
      var tf = 'none';
      var bg = 'transparent';

      if (w.accent && (mode !== 'block' || done)) color = 'var(--md-sys-color-tertiary)';

      if (mode === 'fill') {
        if (done) {
          color = w.accent ? 'var(--md-sys-color-tertiary)' : 'var(--md-sys-color-on-surface)';
          op = '1';
        } else if (spoken) {
          color = w.accent ? 'var(--md-sys-color-tertiary)' : 'var(--md-sys-color-primary)';
          op = '1';
          tf = 'scale(' + (1 + 0.05 * springSnap(u)).toFixed(4) + ')';
        }
      } else if (mode === 'pop' || mode === 'bounce') {
        var over = springPop(u);           /* 0 -> ~1.08 -> 1 */
        if (done) {
          color = w.accent ? 'var(--md-sys-color-tertiary)' : 'var(--md-sys-color-on-surface)';
          op = '0.78';
        } else if (spoken) {
          color = w.accent ? 'var(--md-sys-color-tertiary)' : 'var(--md-sys-color-primary)';
          op = '1';
          var scale = 1 + 0.24 * (over - 1);
          if (scale < 1) scale = 1 + 0.10 * over;   /* arranque con energía */
          var dip = 0;
          if (mode === 'bounce') {
            dip = over < 1 ? -0.10 * (1 - over) : 0.06 * Math.max(0, over - 1);
          }
          tf = 'scale(' + scale.toFixed(4) + ')' +
               (dip ? ' translateY(' + dip.toFixed(4) + 'em)' : '');
        }
      } else if (mode === 'block') {
        if (spoken) {
          bg = w.accent
            ? 'color-mix(in oklab, var(--md-sys-color-tertiary-container) ' + Math.round(u * 100) + '%, transparent)'
            : 'color-mix(in oklab, var(--md-sys-color-primary-container) ' + Math.round(u * 100) + '%, transparent)';
          color = w.accent ? 'var(--md-sys-color-on-tertiary-container)' : 'var(--md-sys-color-on-primary-container)';
          op = '1';
        } else if (done) {
          color = w.accent ? 'var(--md-sys-color-tertiary)' : 'var(--md-sys-color-on-surface)';
          op = '1';
        }
      } else { /* reveal */
        var rv = clamp01((t - w.tIn) / 0.22);
        var rvE = emphDecel(rv);
        if (rv > 0) {
          color = w.accent ? 'var(--md-sys-color-tertiary)' : 'var(--md-sys-color-on-surface)';
          op = rvE.toFixed(3);
          tf = 'translateY(' + ((1 - rvE) * 0.35).toFixed(4) + 'em)';
        } else {
          op = '0';
          tf = 'translateY(0.35em)';
        }
      }

      span.style.color = color;
      span.style.opacity = op;
      span.style.transform = tf;
      span.style.background = bg;
      if (cfg.pill && mode === 'block') {
        span.style.borderRadius = 'var(--md-sys-shape-corner-full, 9999px)';
        span.style.padding = (spoken || done) ? '0.02em 0.2em' : '0.02em 0.2em 0.02em 0';
      }
    }

    function seekGroup(g, t) {
      var dom = g._dom;
      var a = clamp01((t - g.tIn) / cfg.inDur);
      var aE = emphDecel(a);
      var outStart = g.tOut - cfg.outDur;
      var b = clamp01((t - outStart) / cfg.outDur);

      var ty = (1 - aE) * 0.55;             /* em */
      var op = aE * (1 - b * 0.85);
      var sc = 1 - b * 0.05;
      var blurPx = (1 - aE) * 5;
      dom.style.transform = 'translateY(' + ty.toFixed(3) + 'em) scale(' + sc.toFixed(4) + ')';
      dom.style.opacity = op.toFixed(4);
      dom.style.filter = blurPx > 0.25 ? ('blur(' + blurPx.toFixed(2) + 'px)') : 'none';

      if (cfg.pill) {
        dom.style.background = 'color-mix(in oklab, var(--md-sys-color-surface-container) ' +
          Math.round(78 * aE) + '%, transparent)';
        dom.style.padding = '0.3em 0.65em';
        dom.style.borderRadius = 'var(--md-sys-shape-corner-large, 16px)';
      }

      var spans = spansOf(dom);
      var words = g.words;
      for (var i = 0; i < words.length; i++) {
        if (spans[i]) seekWord(spans[i], words[i], t);
      }
    }

    var stage = {
      el: rootEl,
      captionsEl: cap,

      /** Carga (o re-carga) un track construido con buildTrack. */
      load: function (t) {
        track = t;
        cfg = t.config;
        groups = t.groups;
        applyPosition();
        applyTypography();
        while (cap.firstChild) cap.removeChild(cap.firstChild);
        for (var i = 0; i < groups.length; i++) groups[i]._dom = buildGroupDom(groups[i]);
        built = true;
        return stage;
      },

      config: function () { return cfg; },
      track: function () { return track; },
      isBuilt: function () { return built; },

      /** Estado absoluto en t (segundos desde el inicio del track). */
      seek: function (t) {
        if (!built) return stage;
        for (var i = 0; i < groups.length; i++) {
          var g = groups[i];
          var vis = t >= g.tIn - cfg.inDur && t < g.tOut;
          g._dom.style.display = vis ? 'flex' : 'none';
          if (vis && t >= g.tIn) seekGroup(g, t);
        }
        return stage;
      }
    };

    return stage;
  }

  /* ============================================================ *
   * 6) EXPORT — SRT + ASS v4+ (karaoke por palabra). Compartido por
   *    el exportador CLI (Node) y la forja (browser): una sola fuente.
   *    Colores vía roles resueltos con m3kit (sin hex hardcodeados).
   * ============================================================ */

  var BRAND_PRESETS = { slam: true, outline: true };

  function pad2(n, w) { return String(n).padStart(w || 2, '0'); }

  function assTime(t) {
    var cs = Math.round(Math.max(0, t) * 100);
    var h = Math.floor(cs / 360000);
    var m = Math.floor((cs % 360000) / 6000);
    var s = Math.floor((cs % 6000) / 100);
    return h + ':' + pad2(m) + ':' + pad2(s) + '.' + pad2(cs % 100);
  }

  function srtTime(t) {
    var ms = Math.round(Math.max(0, t) * 1000);
    var h = Math.floor(ms / 3600000);
    var m = Math.floor((ms % 3600000) / 60000);
    var s = Math.floor((ms % 60000) / 1000);
    return pad2(h) + ':' + pad2(m) + ':' + pad2(s) + ',' + pad2(ms % 1000, 3);
  }

  /** #rrggbb -> &HAABBGGRR (A en TRANSPARENCIA: 00 = opaco). */
  function assColor(hex, transparency) {
    var m = /^#?([0-9a-fA-F]{6})$/.exec(hex);
    if (!m) throw new Error('hex inválido: ' + hex);
    var A = transparency == null ? '00' : pad2(Math.round(transparency * 255));
    return '&H' + A + m[1].slice(4, 6).toUpperCase() + m[1].slice(2, 4).toUpperCase() + m[1].slice(0, 2).toUpperCase();
  }

  function blendOverBlack(hex, alpha) {
    /* color-mix(..., transparent) no existe en ASS: mezcla a negro. */
    var m = /^#?([0-9a-fA-F]{6})$/.exec(hex);
    function h(v) { return pad2(Math.round(v).toString(16)); }
    return '#' + h(parseInt(m[1].slice(0, 2), 16) * alpha)
               + h(parseInt(m[1].slice(2, 4), 16) * alpha)
               + h(parseInt(m[1].slice(4, 6), 16) * alpha);
  }

  function buildSrt(track) {
    var cfg = track.config;
    function upper(s) { return cfg.uppercase ? s.toUpperCase() : s; }
    var blocks = [];
    for (var i = 0; i < track.groups.length; i++) {
      var g = track.groups[i];
      var rows = layoutLines(g.words, cfg.maxPerLine);
      var text = rows.map(function (row) {
        return row.map(function (w) { return upper(w.text); }).join(' ');
      }).join('\n');
      blocks.push((i + 1) + '\n' + srtTime(g.tIn) + ' --> ' + srtTime(g.tOut) + '\n' + text);
    }
    return blocks.join('\n\n') + '\n';
  }

  /**
   * buildAss(track, theme, roles) -> texto .ass
   *   theme: 'dark' | 'light'   roles: { light: {...36}, dark: {...36} } de M3Kit.
   *   fill/block -> un Dialogue por grupo con \kf por palabra.
   *   pop/bounce/reveal -> un Dialogue por palabra con \t (aproximación fiel
   *   del timing; el pop físico completo solo existe en el render HTML).
   */
  function buildAss(track, theme, roles) {
    var cfg = track.config;
    var R = roles[theme] || roles.dark;
    var isBrand = !!BRAND_PRESETS[cfg.preset];
    var fontName = isBrand ? 'Anton' : 'Inter';
    var playResX = 1080, playResY = 1920;
    var fontSize = Math.round((cfg.size * cfg.sizeScale) / 100 * playResX);
    var bold = (!isBrand && cfg.weight >= 700) ? -1 : 0;

    var primary = assColor(R.primary);
    var accent = assColor(R.tertiary);
    var base = assColor(R['on-surface']);
    var pending = assColor(blendOverBlack(R['on-surface'], 0.38), 0.38);
    var outline = assColor(blendOverBlack(R.shadow, 0.62));

    var alignMap = { bottom: 2, mid: 5, top: 8 };
    var alignment = alignMap[cfg.pos] || 2;
    var marginV = alignment === 2 ? Math.round(0.20 * playResY)
      : (alignment === 8 ? Math.round(0.12 * playResY) : 0);
    var marginLR = Math.round(cfg.insetX * playResX) + 20;

    function upper(s) { return cfg.uppercase ? s.toUpperCase() : s; }

    var header = [
      '[Script Info]',
      '; Generado por captionkit — karaoke por palabra, colores del esquema de la cuenta',
      '; preset ' + cfg.preset + ' | modo ' + cfg.mode + ' | tema ' + theme,
      'Title: captionkit captions',
      'ScriptType: v4.00+',
      'WrapStyle: 2',
      'ScaledBorderAndShadow: yes',
      'PlayResX: ' + playResX,
      'PlayResY: ' + playResY,
      '',
      '[V4+ Styles]',
      'Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding',
      'Style: CK,' + fontName + ',' + fontSize + ',' + primary + ',' + pending + ',' + outline +
        ',&H96000000,' + bold + ',0,0,0,100,100,0,0,1,2,2,' + alignment + ',' + marginLR + ',' + marginLR + ',' + marginV + ',1',
      '',
      '[Events]',
      'Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text'
    ];

    var events = [];
    var usesKaraoke = cfg.mode === 'fill' || cfg.mode === 'block';
    void base;

    for (var gi = 0; gi < track.groups.length; gi++) {
      var g = track.groups[gi];
      if (usesKaraoke) {
        var parts = [];
        for (var wi = 0; wi < g.words.length; wi++) {
          var w = g.words[wi];
          var cs = Math.max(1, Math.round((w.tOut - w.tIn) * 100));
          var tag = (w.accent ? '{\\c' + accent + '}' : '') + '{\\kf' + cs + '}';
          parts.push(tag + upper(w.text));
        }
        events.push('Dialogue: 0,' + assTime(g.tIn) + ',' + assTime(g.tOut) + ',CK,,0,0,0,,' + parts.join(' '));
      } else {
        for (var wi2 = 0; wi2 < g.words.length; wi2++) {
          var w2 = g.words[wi2];
          var end = w2.tOut + Math.min(0.3, cfg.hold);
          for (var wj = 0; wj < g.words.length; wj++) {
            if (g.words[wj] !== w2 && g.words[wj].tIn >= w2.tOut && g.words[wj].tIn < end) {
              end = g.words[wj].tIn;
            }
          }
          var cs2 = Math.max(1, Math.round((w2.tOut - w2.tIn) * 100));
          var text2 = (w2.accent ? '{\\c' + accent + '}' : '') + upper(w2.text);
          if (cfg.mode === 'pop' || cfg.mode === 'bounce') {
            text2 = '{\\t(0,' + Math.round(cs2 * 1.4) + ',\\fscx118\\fscy118)' +
                    '\\t(' + Math.round(cs2 * 1.4) + ',' + Math.round(cs2 * 2.6) + ',\\fscx100\\fscy100)}' + text2;
          } else { /* reveal */
            text2 = '{\\t(0,120,\\alpha&H00&)}' + text2;
          }
          events.push('Dialogue: 0,' + assTime(w2.tIn) + ',' + assTime(end) + ',CK,,0,0,0,,' + text2);
        }
      }
    }
    return header.join('\n') + '\n' + events.join('\n') + '\n';
  }

  return {
    VERSION: VERSION,
    PRESETS: PRESETS,
    MODES: MODES,
    SAFE: SAFE,
    POS: POS,
    PAUSE: PAUSE,
    tokenize: tokenize,
    timeWords: timeWords,
    buildTrack: buildTrack,
    createStage: createStage,
    buildSrt: buildSrt,
    buildAss: buildAss
  };
});
