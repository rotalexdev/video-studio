/**
 * narrative/poll-chips — Encuesta de chips M3: la pregunta tira opciones
 * filter-chip, y en pickAt la elegida se marca con el check del spec mientras
 * las otras se apagan. Cierre con la revelación.
 *
 * Ocasión narrativa: engagement puro de vertical. "¿Qué es lo que más te
 * frena?" — las opciones bajan una a una (backOut, caída con asentamiento),
 * la voz puede dejar pensar, y el "resultado" marca la elegida. La marca de
 * selección M3 es UNA: fondo secondary-container + check + borde que muere;
 * el micro-pop de escala al marcar es el remate físico.
 *
 * Secuencia:
 *   1. Pregunta entra palabra a palabra (quadOut, stagger 40ms).
 *   2. Chips caen con backOut(1.5) escalonados (55ms) desde arriba.
 *   3. En pickAt: la elegida -> .is-selected (check + secondary-container)
 *      con spring pop de escala; las demás bajan a 42% de opacidad
 *      (semántica M3 de "no elegido", sin desaparecer).
 *   4. La línea de cierre sube con emphDecel; salida contra el tOut real.
 *
 * Sin estados interactivos: TODO es función absoluta de t, el check es la
 * clase is-selected del componente m3kit (sin transición fuera de
 * [data-m3-interactive], como corresponde en un stage determinista).
 */
(function (C) {
  'use strict';
  C.register({
    id: 'narrative/poll-chips',
    title: 'Poll Chips',
    category: 'narrative',
    layer: 'content',
    intent: 'Ask a question with M3 filter chips, then mark the answer with the spec selection state.',
    requires: ['m3kit'],
    params: {
      question: { type: 'string', default: '¿qué es lo que más te frena?' },
      options: { type: 'string[]', default: ['el cansancio', 'la motivación', 'no saber empezar', 'compararse'] },
      pickIndex: { type: 'number', default: 2 },
      pickAt: { type: 'number', default: 1.6 },
      close: { type: 'string', default: 'casi nadie lo admite: es la tercera.' },
      size: { type: 'number', default: 3.3, min: 1.5 }
    },
    mount: function (stage, p) {
      if (!window.M3Kit) throw new Error('[poll-chips] requiere m3kit (m3/vendor/mcu.iife.js + m3/m3kit.js)');
      var u = C.util, E = C.Ease, T = C.Text, M = window.M3Kit;

      var el = document.createElement('div');
      u.fill(el);
      el.style.display = 'flex';
      el.style.alignItems = 'center';
      el.style.justifyContent = 'center';
      el.style.padding = '9cqw';

      var scale = document.createElement('div');
      scale.style.fontSize = p.size + 'cqw';
      scale.style.width = '100%';
      scale.style.maxWidth = '22em';
      scale.style.display = 'flex';
      scale.style.flexDirection = 'column';
      scale.style.alignItems = 'center';
      scale.style.gap = '1.5em';
      el.appendChild(scale);

      /* Pregunta palabra a palabra. */
      var q = document.createElement('div');
      q.style.font = 'var(--md-sys-typescale-headline-small)';
      q.style.letterSpacing = 'var(--md-sys-typescale-headline-small-letter-spacing)';
      q.style.color = 'var(--md-sys-color-on-surface)';
      q.style.textAlign = 'center';
      q.style.lineHeight = '1.3';
      scale.appendChild(q);
      var qWords = T.splitWords(q, String(p.question));

      /* Columna de chips (stretched). */
      var col = document.createElement('div');
      col.style.display = 'flex';
      col.style.flexDirection = 'column';
      col.style.gap = '0.8em';
      col.style.width = '100%';
      col.style.alignItems = 'stretch';
      scale.appendChild(col);

      var list = Array.isArray(p.options) ? p.options : String(p.options).split('|');
      var chips = list.map(function (label) {
        var c = M.chip({ label: label, filter: true });
        c.el.style.justifyContent = 'center';
        c.el.style.height = '2.6em';
        c.el.style.opacity = '0';
        col.appendChild(c.el);
        return c;
      });

      /* Cierre. */
      var closeEl = document.createElement('div');
      closeEl.style.font = 'var(--md-sys-typescale-body-large)';
      closeEl.style.letterSpacing = 'var(--md-sys-typescale-body-large-letter-spacing)';
      closeEl.style.color = 'var(--md-sys-color-on-surface-variant)';
      closeEl.style.textAlign = 'center';
      closeEl.textContent = p.close;
      closeEl.style.opacity = '0';
      scale.appendChild(closeEl);

      var tOutAt = Infinity;

      function paint(t) {
        /* Pregunta. */
        for (var i = 0; i < qWords.length; i++) {
          var wk = E.quadOut(E.seg(t, 0.06 + i * 0.04, 0.3));
          qWords[i].el.style.opacity = wk.toFixed(3);
          qWords[i].el.style.transform = 'translateY(' + ((1 - wk) * 0.7).toFixed(3) + 'em)';
        }

        /* Chips: caen con backOut escalonado. */
        var qEnd = 0.06 + qWords.length * 0.04 + 0.12;
        for (var j = 0; j < chips.length; j++) {
          var ck = E.backOut(E.seg(t, qEnd + j * 0.055, 0.42), 1.5);
          chips[j].el.style.opacity = u.clamp(ck * 2, 0, 1).toFixed(3);
          chips[j].el.style.transform = 'translateY(' + ((1 - u.clamp(ck, 0, 1)) * -1.1).toFixed(3) + 'em)';
        }

        /* Marcado: estado M3 + pop físico (seno medio, 0.5s) + apagado de los demás. */
        var picked = chips[p.pickIndex] || chips[0];
        var on = t >= p.pickAt;
        picked.set(on);
        var pulse = on ? Math.sin(Math.PI * u.clamp((t - p.pickAt) / 0.5, 0, 1)) : 0;
        picked.el.style.transform = 'scale(' + (1 + 0.08 * pulse).toFixed(4) + ')';
        for (var k = 0; k < chips.length; k++) {
          if (chips[k] !== picked) {
            var dimK = E.seg(t, p.pickAt, 0.35);
            chips[k].el.style.opacity = String(u.clamp(1 - dimK * 0.58, 0, 1));
          }
        }

        /* Cierre. */
        var lk = E.emphDecel(E.seg(t, p.pickAt + 0.45, 0.42));
        closeEl.style.opacity = lk.toFixed(3);
        closeEl.style.transform = 'translateY(' + ((1 - lk) * 0.6).toFixed(3) + 'em)';

        /* Salida. */
        if (tOutAt !== Infinity) {
          var ok = E.seg(t, tOutAt - 0.3, 0.3);
          if (ok > 0) {
            scale.style.opacity = String(1 - ok);
            scale.style.transform = 'translateY(' + (-E.emphAccel(ok) * 1.2).toFixed(3) + 'em)';
          }
        }
      }
      return {
        el: el,
        seek: paint,
        setTimeWindow: function (tIn, tOut) { tOutAt = tOut; }
      };
    }
  });
})(window.CueLib);
