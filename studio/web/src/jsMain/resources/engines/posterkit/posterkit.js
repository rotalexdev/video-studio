/**
 * posterkit.js — posters de marca deterministas para la matriz faceless:
 * covers de video (9:16), stat-hero, quote-poster (1:1) y endcards.
 * Estáticos por diseño: un spec -> un DOM -> un PNG (Playwright). Sin
 * animación, sin seek: la exportación es un screenshot de un estado único.
 *
 * Reglas (las mismas del proyecto):
 *  - Colores: SOLO var(--md-sys-color-*) + color-mix() sobre tokens. Cero hex.
 *  - Tipos: var(--md-ref-typeface-brand) (Anton) y plain (Inter) — OFL.
 *  - Escalado: .pk-stage es container (container-type:size); todo en cqw.
 *  - Safe zones: el contenido crítico vive dentro de la banda central
 *    (la grilla de TikTok recorta el cover: banda segura ~12%..78%).
 *
 * Script CLASICO (file://) + module.exports para Node/Playwright.
 *
 * API:
 *   PosterKit.TEMPLATES                     -> { id: { label, fields, render } }
 *   PosterKit.render(container, spec)       -> { el, update(spec) }
 *   PosterKit.fieldSchema(id)               -> esquema de campos del template
 */
(function (root, factory) {
  var PK = factory(root);
  root.PosterKit = PK;
  if (typeof module !== 'undefined' && module.exports) module.exports = PK;
})(typeof window !== 'undefined' ? window : globalThis, function (root) {
  'use strict';

  var VERSION = '0.1.0';

  /* ============================================================ *
   * 1) CSS — inyección idempotente. Solo tokens.
   * ============================================================ */

  var PK_CSS = [
    '/* posterkit — posters deterministas. Solo tokens M3. */',
    '.pk-stage { position: relative; overflow: hidden; container-type: size;',
    '  background: var(--md-sys-color-surface); color: var(--md-sys-color-on-surface);',
    '  font-family: var(--md-ref-typeface-plain, system-ui, sans-serif); }',
    '.pk-stage * { margin: 0; padding: 0; box-sizing: border-box; }',
    '/* deco: dos washes radiales con containers (marca sin asustar) */',
    '.pk-deco { position: absolute; inset: 0; pointer-events: none; }',
    '.pk-deco::before, .pk-deco::after { content: ""; position: absolute; border-radius: 50%; }',
    '.pk-deco::before { width: 90%; height: 46%; left: -28%; top: -14%;',
    '  background: color-mix(in oklab, var(--md-sys-color-primary-container) 72%, transparent); }',
    '.pk-deco::after { width: 74%; height: 38%; right: -20%; bottom: -10%;',
    '  background: color-mix(in oklab, var(--md-sys-color-tertiary-container) 58%, transparent); }',
    '.pk-deco--off::before, .pk-deco--off::after { display: none; }',
    '.pk-body { position: absolute; inset: 0; display: flex; flex-direction: column;',
    '  padding: 9cqw 8cqw; gap: 3cqw; }',
    '',
    '/* kicker chip */',
    '.pk-kicker { align-self: flex-start; display: inline-flex; align-items: center; gap: 1.2cqw;',
    '  padding: 1.4cqw 3.2cqw; border-radius: var(--md-sys-shape-corner-small, 8px);',
    '  background: var(--md-sys-color-secondary-container); color: var(--md-sys-color-on-secondary-container);',
    '  font: 600 2.6cqw/1 var(--md-ref-typeface-plain); letter-spacing: 0.14em; }',
    '',
    '/* tipografía display */',
    '.pk-display { font-family: var(--md-ref-typeface-brand); font-weight: 400;',
    '  text-transform: uppercase; line-height: 1.02; letter-spacing: 0.005em;',
    '  color: var(--md-sys-color-on-surface); word-break: break-word; }',
    '.pk-display .pk-accent { color: var(--md-sys-color-primary); }',
    '.pk-sub { font: 500 3.4cqw/1.4 var(--md-ref-typeface-plain);',
    '  color: var(--md-sys-color-on-surface-variant); }',
    '',
    '/* stat-hero */',
    '.pk-statrow { display: flex; align-items: baseline; gap: 1.6cqw;',
    '  color: var(--md-sys-color-primary); }',
    '.pk-stat { font-family: var(--md-ref-typeface-brand); font-weight: 400;',
    '  font-size: 24cqw; line-height: 0.95; letter-spacing: -0.01em; }',
    '.pk-suffix { font-family: var(--md-ref-typeface-brand); font-size: 12cqw; line-height: 1; }',
    '.pk-delta { align-self: flex-start; display: inline-flex; align-items: center; gap: 1cqw;',
    '  padding: 1.2cqw 2.6cqw; border-radius: 9999px; font: 700 2.8cqw/1 var(--md-ref-typeface-plain); }',
    '.pk-delta--up { background: var(--md-sys-color-tertiary-container); color: var(--md-sys-color-on-tertiary-container); }',
    '.pk-delta--down { background: var(--md-sys-color-error-container); color: var(--md-sys-color-on-error-container); }',
    '.pk-ring { position: relative; width: 34cqw; aspect-ratio: 1; }',
    '.pk-ring svg { display: block; width: 100%; height: 100%; }',
    '',
    '/* quote */',
    '.pk-quote { font: 600 6.4cqw/1.28 var(--md-ref-typeface-plain);',
    '  color: var(--md-sys-color-on-surface); }',
    '.pk-quote::before { content: "\\201C"; display: block;',
    '  font: 400 14cqw/0.6 var(--md-ref-typeface-brand); color: var(--md-sys-color-primary); }',
    '.pk-author { font: 500 3.2cqw/1 var(--md-ref-typeface-plain); letter-spacing: 0.1em;',
    '  text-transform: uppercase; color: var(--md-sys-color-on-surface-variant); }',
    '.pk-rule { width: 12cqw; height: 0.7cqw; border-radius: 9999px;',
    '  background: var(--md-sys-color-primary); }',
    '',
    '/* endcard */',
    '.pk-avatar { width: 22cqw; aspect-ratio: 1; border-radius: 50%; display: flex;',
    '  align-items: center; justify-content: center;',
    '  background: var(--md-sys-color-primary-container); color: var(--md-sys-color-on-primary-container);',
    '  font: 400 9cqw/1 var(--md-ref-typeface-brand);',
    '  border: 0.6cqw solid var(--md-sys-color-surface);',
    '  box-shadow: var(--md-sys-elevation-level2, none); }',
    '.pk-handle { font: 600 4.6cqw/1 var(--md-ref-typeface-plain); color: var(--md-sys-color-on-surface); }',
    '.pk-tease { font: 500 3.2cqw/1.3 var(--md-ref-typeface-plain); letter-spacing: 0.12em;',
    '  text-transform: uppercase; color: var(--md-sys-color-on-surface-variant); }',
    '.pk-btn { display: inline-flex; align-items: center; gap: 1.6cqw; align-self: flex-start;',
    '  padding: 3cqw 6cqw; border-radius: 9999px;',
    '  background: var(--md-sys-color-primary); color: var(--md-sys-color-on-primary);',
    '  font: 600 3.6cqw/1 var(--md-ref-typeface-plain); letter-spacing: 0.08em; }',
    '.pk-btn .pk-ico { width: 4.2cqw; height: 4.2cqw; stroke: currentColor; fill: none;',
    '  stroke-width: 2.4; stroke-linecap: round; stroke-linejoin: round; }',
    '.pk-list { display: flex; flex-direction: column; gap: 2.6cqw; }',
    '.pk-item { display: flex; align-items: center; gap: 2.6cqw;',
    '  background: var(--md-sys-color-surface-container); border-radius: var(--md-sys-shape-corner-medium, 12px);',
    '  padding: 3.2cqw 4cqw; font: 500 4cqw/1.2 var(--md-ref-typeface-plain);',
    '  color: var(--md-sys-color-on-surface); }',
    '.pk-item .pk-ico { width: 5cqw; height: 5cqw; flex: none; stroke: var(--md-sys-color-primary);',
    '  fill: none; stroke-width: 2.6; stroke-linecap: round; stroke-linejoin: round; }',
    '.pk-item .pk-n { color: var(--md-sys-color-primary); font-weight: 800; }',
    '',
    '/* footer común */',
    '.pk-foot { margin-top: auto; display: flex; align-items: center; gap: 2.4cqw;',
    '  color: var(--md-sys-color-on-surface-variant);',
    '  font: 600 2.8cqw/1 var(--md-ref-typeface-plain); letter-spacing: 0.06em; }',
    '.pk-foot .pk-dot { width: 1.2cqw; height: 1.2cqw; border-radius: 50%;',
    '  background: var(--md-sys-color-primary); }',
    '.pk-mid { margin: auto 0; display: flex; flex-direction: column; gap: 3cqw;',
    '  align-items: flex-start; max-width: 100%; }',
    '.pk-spacer { flex: 1; }',
    '',
    '/* icono SVG por defecto */',
    '.pk-ico { width: 4.5cqw; height: 4.5cqw; stroke: currentColor; fill: none;',
    '  stroke-width: 2.4; stroke-linecap: round; stroke-linejoin: round; }'
  ].join('\n');

  var stylesInjected = false;
  function injectStyles() {
    if (stylesInjected || typeof document === 'undefined') return false;
    var id = 'posterkit';
    var s = document.getElementById(id);
    if (!s) {
      s = document.createElement('style');
      s.id = id;
      document.head.appendChild(s);
    }
    s.textContent = PK_CSS;
    stylesInjected = true;
    return true;
  }

  /* ============================================================ *
   * 2) helpers
   * ============================================================ */

  function el(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    return e;
  }

  function svgEl(cls, d) {
    var NS = 'http://www.w3.org/2000/svg';
    var svg = document.createElementNS(NS, 'svg');
    svg.setAttribute('viewBox', '0 0 24 24');
    svg.setAttribute('class', cls || 'pk-ico');
    svg.setAttribute('aria-hidden', 'true');
    var path = document.createElementNS(NS, 'path');
    path.setAttribute('d', d);
    svg.appendChild(path);
    return svg;
  }

  var ICONS = {
    check: 'M20 6L9 17l-5-5',
    arrow: 'M5 12h14m-6-6l6 6-6 6',
    north: 'M12 19V5m-6 6l6-6 6 6',
    bolt: 'M13 2L3 14h7l-1 8 10-12h-7l1-8z'
  };

  /** Reparto balanceado de palabras en N líneas por caracteres (sin medir). */
  function balancedLines(text, n) {
    var words = String(text).trim().split(/\s+/).filter(Boolean);
    if (words.length === 0) return [];
    if (n <= 1) return [words.join(' ')];
    var lines = [];
    var total = words.reduce(function (a, w) { return a + w.length + 1; }, 0);
    var acc = 0;
    var cur = [];
    for (var i = 0; i < words.length; i++) {
      cur.push(words[i]);
      acc += words[i].length + 1;
      var cut = lines.length < n - 1 && acc >= total * ((lines.length + 1) / n);
      if (cut) { lines.push(cur.join(' ')); cur = []; }
    }
    if (cur.length) lines.push(cur.join(' '));
    return lines;
  }

  /** Escalera de tamaño: línea más larga -> cqw (clamps por template). */
  function fitCqw(lines, max, min) {
    var longest = lines.reduce(function (a, l) { return Math.max(a, l.length); }, 0);
    var byLen = 110 / Math.max(6, longest);
    return Math.max(min, Math.min(max, byLen));
  }

  /** Marca *palabra* -> span.pk-accent dentro del contenedor dado. */
  function fillAccent(node, text) {
    var parts = String(text).split(/\*([^*]+)\*/);
    for (var i = 0; i < parts.length; i++) {
      if (i % 2 === 1) node.appendChild(el('span', 'pk-accent', parts[i]));
      else if (parts[i]) node.appendChild(document.createTextNode(parts[i]));
    }
  }

  function aspectStyle(aspect) {
    if (aspect === '1:1') return '1 / 1';
    if (aspect === '4:5') return '4 / 5';
    return '9 / 16';
  }

  function ringSvg(percent) {
    var NS = 'http://www.w3.org/2000/svg';
    var svg = document.createElementNS(NS, 'svg');
    svg.setAttribute('viewBox', '0 0 100 100');
    var R = 44, C = 2 * Math.PI * R;
    var frac = Math.max(0, Math.min(1, Number(percent) / 100 || 0));
    var track = document.createElementNS(NS, 'circle');
    track.setAttribute('cx', '50'); track.setAttribute('cy', '50'); track.setAttribute('r', String(R));
    track.setAttribute('fill', 'none');
    track.setAttribute('stroke', 'var(--md-sys-color-surface-container-highest)');
    track.setAttribute('stroke-width', '9');
    var act = document.createElementNS(NS, 'circle');
    act.setAttribute('cx', '50'); act.setAttribute('cy', '50'); act.setAttribute('r', String(R));
    act.setAttribute('fill', 'none');
    act.setAttribute('stroke', 'var(--md-sys-color-primary)');
    act.setAttribute('stroke-width', '9');
    act.setAttribute('stroke-linecap', 'round');
    act.setAttribute('transform', 'rotate(-90 50 50)');
    act.setAttribute('stroke-dasharray', (C * frac).toFixed(2) + ' ' + (C - C * frac).toFixed(2));
    svg.appendChild(track); svg.appendChild(act);
    return svg;
  }

  function foot(spec) {
    var f = el('div', 'pk-foot');
    if (spec.cta) f.appendChild(el('span', null, spec.cta));
    if (spec.tag) {
      f.appendChild(el('span', 'pk-dot'));
      f.appendChild(el('span', null, spec.tag));
    }
    return f;
  }

  function midBlock() { return el('div', 'pk-mid'); }

  function body(spec, decoOn) {
    var stage = el('div', 'pk-stage');
    stage.style.aspectRatio = aspectStyle(spec.aspect || '9:16');
    var deco = el('div', 'pk-deco' + (decoOn === false ? ' pk-deco--off' : ''));
    var bd = el('div', 'pk-body');
    stage.appendChild(deco);
    stage.appendChild(bd);
    return { stage: stage, body: bd };
  }

  /* ============================================================ *
   * 3) TEMPLATES
   * ============================================================ */

  var TEMPLATES = {

    /** COVER 9:16 — statement gigante con acento, para la grilla. */
    'cover-statement': {
      label: 'Cover · statement',
      fields: {
        kicker: 'Sección (chip superior)',
        statement: 'Frase gigante (*palabra* = acento)',
        sub: 'Bajada de apoyo (opcional)',
        cta: 'Footer · cuenta',
        tag: 'Footer · serie',
        deco: 'Washes de marca (sí/no)'
      },
      defaults: {
        aspect: '9:16', deco: true,
        kicker: 'MENTALIDAD FEROZ',
        statement: 'LA MOTIVACIÓN SE ACABA. EL *SISTEMA* NO.',
        sub: 'Lo que sostiene cuando el ánimo baja.',
        cta: '@mentalidad.feroz', tag: 'EP. 12'
      },
      render: function (f) {
        var b = body({ aspect: f.aspect }, f.deco === false ? false : true);
        b.body.appendChild(el('div', 'pk-kicker', f.kicker || ''));
        var mid = midBlock();
        var lines = balancedLines(f.statement || '', 3);
        var d = el('div', 'pk-display');
        d.style.fontSize = fitCqw(lines, 14, 7).toFixed(2) + 'cqw';
        lines.forEach(function (ln) {
          var row = el('div');
          fillAccent(row, ln);
          d.appendChild(row);
        });
        mid.appendChild(d);
        if (f.sub) mid.appendChild(el('div', 'pk-sub', f.sub));
        b.body.appendChild(mid);
        b.body.appendChild(foot(f));
        return b.stage;
      }
    },

    /** COVER 9:16 — pregunta + respuesta corta. */
    'cover-question': {
      label: 'Cover · pregunta',
      fields: {
        kicker: 'Sección (chip superior)',
        question: 'Pregunta gancho',
        answer: 'Respuesta corta',
        cta: 'Footer · cuenta',
        tag: 'Footer · serie',
        deco: 'Washes de marca (sí/no)'
      },
      defaults: {
        aspect: '9:16', deco: true,
        kicker: 'ESTOICO DIARIO',
        question: '¿POR QUÉ *FALLAN* LOS HÁBITOS?',
        answer: 'Porque dependen del ánimo. Los sistemas no.',
        cta: '@estoico.diario', tag: 'SERIE · COSTUMBRES'
      },
      render: function (f) {
        var b = body({ aspect: f.aspect }, f.deco === false ? false : true);
        b.body.appendChild(el('div', 'pk-kicker', f.kicker || ''));
        var mid = midBlock();
        var lines = balancedLines(f.question || '', 3);
        var d = el('div', 'pk-display');
        d.style.fontSize = fitCqw(lines, 12.5, 6.5).toFixed(2) + 'cqw';
        lines.forEach(function (ln) {
          var row = el('div');
          fillAccent(row, ln);
          d.appendChild(row);
        });
        mid.appendChild(d);
        mid.appendChild(el('div', 'pk-rule'));
        if (f.answer) mid.appendChild(el('div', 'pk-sub', f.answer));
        b.body.appendChild(mid);
        b.body.appendChild(foot(f));
        return b.stage;
      }
    },

    /** STAT-HERO 9:16 — número gigante + anillo M3. */
    'stat-hero': {
      label: 'Stat · hero',
      fields: {
        kicker: 'Sección (chip superior)',
        value: 'Número',
        suffix: 'Sufijo',
        label: 'Qué mide el número',
        percent: 'Anillo 0-100',
        delta: 'Delta (ej: +12 pts)',
        deltaDir: 'Delta: up | down',
        cta: 'Footer · cuenta',
        tag: 'Footer · serie',
        deco: 'Washes de marca (sí/no)'
      },
      defaults: {
        aspect: '9:16', deco: true,
        kicker: 'RIQUEZA MENTAL',
        value: '92', suffix: '%',
        label: 'de los que empiezan, abandona antes de la semana 8.',
        percent: 92, delta: '+12 pts vs 2024', deltaDir: 'up',
        cta: '@riqueza.mental', tag: 'DATOS'
      },
      render: function (f) {
        var b = body({ aspect: f.aspect }, f.deco === false ? false : true);
        b.body.appendChild(el('div', 'pk-kicker', f.kicker || ''));
        var mid = midBlock();
        var row = el('div', 'pk-statrow');
        row.appendChild(el('div', 'pk-stat', String(f.value != null ? f.value : '0')));
        if (f.suffix) row.appendChild(el('div', 'pk-suffix', String(f.suffix)));
        mid.appendChild(row);
        if (f.delta) {
          var dir = f.deltaDir === 'down' ? 'pk-delta--down' : 'pk-delta--up';
          var dl = el('div', 'pk-delta ' + dir);
          dl.appendChild(svgEl('pk-ico', dir === 'pk-delta--down' ? ICONS.arrow : ICONS.north));
          dl.appendChild(el('span', null, String(f.delta)));
          mid.appendChild(dl);
        }
        var rrow = el('div');
        rrow.style.display = 'flex';
        rrow.style.alignItems = 'center';
        rrow.style.gap = '4cqw';
        var ring = el('div', 'pk-ring');
        ring.appendChild(ringSvg(f.percent != null ? f.percent : 0));
        rrow.appendChild(ring);
        if (f.label) {
          var lb = el('div', 'pk-sub', String(f.label));
          lb.style.maxWidth = '52cqw';
          rrow.appendChild(lb);
        }
        mid.appendChild(rrow);
        b.body.appendChild(mid);
        b.body.appendChild(foot(f));
        return b.stage;
      }
    },

    /** QUOTE 1:1 — cita editorial para post de comunidad. */
    'quote-poster': {
      label: 'Quote · 1:1',
      fields: {
        kicker: 'Sección (chip superior)',
        quote: 'Cita',
        author: 'Autor',
        cta: 'Footer · cuenta',
        tag: 'Footer · serie',
        deco: 'Washes de marca (sí/no)'
      },
      defaults: {
        aspect: '1:1', deco: true,
        kicker: 'ESTOICO DIARIO',
        quote: 'No es que tengamos poco tiempo, es que perdemos mucho.',
        author: 'Séneca',
        cta: '@estoico.diario', tag: 'REFLEXIÓN'
      },
      render: function (f) {
        var b = body({ aspect: f.aspect }, f.deco === false ? false : true);
        b.body.appendChild(el('div', 'pk-kicker', f.kicker || ''));
        var mid = midBlock();
        var q = el('div', 'pk-quote');
        var lines = balancedLines(f.quote || '', 3);
        q.style.fontSize = fitCqw(lines, 6.8, 4.2).toFixed(2) + 'cqw';
        q.appendChild(document.createTextNode(f.quote || ''));
        mid.appendChild(q);
        mid.appendChild(el('div', 'pk-rule'));
        if (f.author) mid.appendChild(el('div', 'pk-author', String(f.author)));
        b.body.appendChild(mid);
        b.body.appendChild(foot(f));
        return b.stage;
      }
    },

    /** ENDCARD 9:16 — avatar + handle + botón seguir (2-3s finales). */
    'endcard-follow': {
      label: 'Endcard · seguir',
      fields: {
        initial: 'Inicial del avatar',
        handle: 'Cuenta',
        tease: 'Línea de enganche',
        btn: 'Texto del botón',
        deco: 'Washes de marca (sí/no)'
      },
      defaults: {
        aspect: '9:16', deco: false,
        initial: 'M', handle: '@mentalidad.feroz',
        tease: 'PARTE 2 MAÑANA EN EL PERFIL',
        btn: 'SEGUIR'
      },
      render: function (f) {
        var b = body({ aspect: f.aspect }, f.deco === false ? false : true);
        var col = el('div');
        col.style.display = 'flex';
        col.style.flexDirection = 'column';
        col.style.alignItems = 'center';
        col.style.gap = '3cqw';
        col.style.margin = 'auto';
        var av = el('div', 'pk-avatar', String(f.initial || 'M').slice(0, 2).toUpperCase());
        col.appendChild(av);
        col.appendChild(el('div', 'pk-handle', f.handle || ''));
        col.appendChild(el('div', 'pk-tease', f.tease || ''));
        var btn = el('div', 'pk-btn');
        btn.appendChild(svgEl('pk-ico', ICONS.bolt));
        btn.appendChild(el('span', null, f.btn || 'SEGUIR'));
        col.appendChild(btn);
        b.body.appendChild(col);
        b.body.appendChild(foot({ cta: f.handle || '', tag: '' }));
        return b.stage;
      }
    },

    /** ENDCARD 9:16 — recap de 3 puntos con checks. */
    'endcard-list': {
      label: 'Endcard · recap',
      fields: {
        title: 'Título',
        items: 'Ítems (separados por |)',
        btn: 'Texto del botón (opcional)',
        cta: 'Footer · cuenta',
        tag: 'Footer · serie',
        deco: 'Washes de marca (sí/no)'
      },
      defaults: {
        aspect: '9:16', deco: false,
        title: '3 REGLAS DEL SISTEMA',
        items: 'Entrena aunque no quieras | Mide solo lo esencial | Repite hasta que aburra',
        btn: 'GUARDÁ ESTE VIDEO',
        cta: '@mentalidad.feroz', tag: 'RECAP'
      },
      render: function (f) {
        var b = body({ aspect: f.aspect }, f.deco === false ? false : true);
        var mid = midBlock();
        var lines = balancedLines(f.title || '', 2);
        var d = el('div', 'pk-display');
        d.style.fontSize = fitCqw(lines, 8.5, 5.5).toFixed(2) + 'cqw';
        d.textContent = f.title || '';
        mid.appendChild(d);
        var list = el('div', 'pk-list');
        String(f.items || '').split('|').map(function (s) { return s.trim(); })
          .filter(Boolean).forEach(function (it, i) {
            var row = el('div', 'pk-item');
            row.appendChild(svgEl('pk-ico', ICONS.check));
            row.appendChild(el('span', null, String(i + 1) + '. ' + it));
            list.appendChild(row);
          });
        mid.appendChild(list);
        if (f.btn) {
          var btn = el('div', 'pk-btn');
          btn.appendChild(svgEl('pk-ico', ICONS.bolt));
          btn.appendChild(el('span', null, f.btn));
          mid.appendChild(btn);
        }
        b.body.appendChild(mid);
        b.body.appendChild(foot(f));
        return b.stage;
      }
    }
  };

  /* ============================================================ *
   * 4) RENDER
   * ============================================================ */

  function mergeSpec(spec) {
    var t = TEMPLATES[spec && spec.template];
    if (!t) throw new Error('[PosterKit] template desconocido: ' + (spec && spec.template));
    var merged = {};
    for (var k in t.defaults) merged[k] = t.defaults[k];
    for (var k2 in spec) merged[k2] = spec[k2];
    return merged;
  }

  /**
   * render(container, spec) -> { el, update(spec) }
   * spec: { template, aspect?, ...fields } — los defaults completan el resto.
   */
  function render(container, spec) {
    injectStyles();
    var merged = mergeSpec(spec);
    var tpl = TEMPLATES[merged.template];
    var rootEl = tpl.render(merged);
    rootEl.setAttribute('data-pk', merged.template);
    (container || root.document && root.document.body).appendChild(rootEl);
    return {
      el: rootEl,
      update: function (next) {
        var m2 = mergeSpec(Object.assign({}, merged, next || {}));
        var tpl2 = TEMPLATES[m2.template];
        var fresh = tpl2.render(m2);
        fresh.setAttribute('data-pk', m2.template);
        if (rootEl.parentNode) rootEl.parentNode.replaceChild(fresh, rootEl);
        rootEl = fresh;
        merged = m2;
        return this;
      },
      spec: function () { return merged; }
    };
  }

  function fieldSchema(templateId) {
    var t = TEMPLATES[templateId];
    if (!t) return null;
    return { label: t.label, fields: t.fields, defaults: t.defaults };
  }

  return {
    VERSION: VERSION,
    TEMPLATES: TEMPLATES,
    ICONS: ICONS,
    render: render,
    fieldSchema: fieldSchema,
    balancedLines: balancedLines,
    fitCqw: fitCqw
  };
});
