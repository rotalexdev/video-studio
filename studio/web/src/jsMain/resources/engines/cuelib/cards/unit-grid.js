/**
 * data/unit-grid — Proporción como unidades: N de M puntos se encienden.
 *
 * El dato más convincente del mundo es una grilla de 100 puntos donde se
 * encienden 73. Coreografía:
 *   1. Los puntos se encienden en ONDA DIAGONAL (delay = (fila+columna)*wave),
 *      cada uno con pop backOut(1.6) de 0.24s — el dato "llueve" sobre la
 *      grilla con textura, no de golpe.
 *   2. Cuando la onda termina, los puntos apagados caen a 22% de opacidad
 *      (emphasized-accelerate): la proporción queda leída de un vistazo.
 *   3. El número (Anton) rueda hacia `value` con expo.out mientras la onda
 *      avanza, con el sufijo pegado; el rótulo entra al final (emphDecel).
 *
 * Si suffix === '%', se encienden round(value/100 * celdas); si no, se
 * interpretan como cantidad de celdas (ej. "9 de cada 10").
 */
(function (C) {
  'use strict';
  C.register({
    id: 'data/unit-grid',
    title: 'Unit Grid',
    category: 'data',
    layer: 'data',
    intent: 'Light up value-of-total units in a diagonal wave with the number rolling — proportion data that reads at a glance.',
    params: {
      rows: { type: 'number', default: 10, min: 2, max: 14 },
      cols: { type: 'number', default: 10, min: 2, max: 14 },
      value: { type: 'number', default: 73, min: 0 },
      suffix: { type: 'string', default: '%' },
      label: { type: 'string', default: 'abandona en la semana 2' },
      wave: { type: 'number', default: 0.022, min: 0.005 },
      dotDur: { type: 'number', default: 0.24, min: 0.08 },
      rollDur: { type: 'number', default: 1.2, min: 0.2 },
      start: { type: 'number', default: 0.25, min: 0 }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);

      var inner = document.createElement('div');
      inner.style.position = 'absolute';
      inner.style.inset = '0';
      inner.style.display = 'flex';
      inner.style.flexDirection = 'column';
      inner.style.alignItems = 'center';
      inner.style.justifyContent = 'center';
      inner.style.gap = '4cqh';
      inner.style.padding = '8cqw';
      el.appendChild(inner);

      var cells = p.rows * p.cols;
      var count = p.suffix === '%'
        ? Math.round(u.clamp(p.value, 0, 100) / 100 * cells)
        : Math.min(Math.round(p.value), cells);

      /* Grilla. */
      var grid = document.createElement('div');
      grid.style.display = 'grid';
      grid.style.gridTemplateColumns = 'repeat(' + p.cols + ', 1fr)';
      grid.style.gap = '1.4cqw';
      grid.style.width = '76cqw';
      inner.appendChild(grid);

      var dots = [];
      for (var r = 0; r < p.rows; r++) {
        for (var c = 0; c < p.cols; c++) {
          var idx = r * p.cols + c;
          var dot = document.createElement('div');
          dot.style.aspectRatio = '1 / 1';
          dot.style.borderRadius = '50%';
          dot.style.background = idx < count
            ? 'var(--md-sys-color-primary)'
            : 'var(--md-sys-color-on-surface-variant)';
          dot.style.opacity = '0';
          dot.style.transform = 'scale(0.3)';
          grid.appendChild(dot);
          dots.push({
            el: dot,
            on: idx < count,
            delay: (r + c) * p.wave
          });
        }
      }

      /* Número + sufijo. */
      var numRow = document.createElement('div');
      numRow.style.display = 'flex';
      numRow.style.alignItems = 'baseline';
      numRow.style.gap = '0.6cqw';
      numRow.style.opacity = '0';
      var num = document.createElement('div');
      num.style.fontFamily = 'var(--cl-font-display)';
      num.style.fontSize = '17cqw';
      num.style.lineHeight = '1';
      num.style.color = 'var(--md-sys-color-on-surface)';
      num.style.fontVariantNumeric = 'tabular-nums';
      num.textContent = '0';
      var suf = document.createElement('div');
      suf.style.fontFamily = 'var(--cl-font-display)';
      suf.style.fontSize = '9cqw';
      suf.style.color = 'var(--md-sys-color-primary)';
      suf.textContent = p.suffix;
      numRow.appendChild(num);
      numRow.appendChild(suf);
      inner.appendChild(numRow);

      /* Rótulo. */
      var label = document.createElement('div');
      label.style.fontFamily = 'var(--cl-font-body)';
      label.style.fontSize = '4.4cqw';
      label.style.fontWeight = '600';
      label.style.color = 'var(--md-sys-color-on-surface-variant)';
      label.style.textAlign = 'center';
      label.style.opacity = '0';
      label.textContent = p.label;
      inner.appendChild(label);

      var tOutAt = Infinity;

      function paint(t) {
        /* Onda diagonal de encendido + apagado de los no-lit al final. */
        var lastDelay = (p.rows + p.cols - 2) * p.wave;
        for (var i = 0; i < dots.length; i++) {
          var d = dots[i];
          var k = E.backOut(E.seg(t, p.start + d.delay, p.dotDur), 1.6);
          d.el.style.opacity = String(u.clamp(k, 0, 1));
          d.el.style.transform = 'scale(' + u.clamp(0.3 + 0.7 * k, 0.3, 1).toFixed(4) + ')';
          if (!d.on) {
            var dimK = E.emphAccel(E.seg(t, p.start + lastDelay + p.dotDur + 0.1, 0.35));
            d.el.style.opacity = String(u.clamp(k * (1 - 0.78 * dimK), 0, 1));
          }
        }

        /* Número rueda con expo.out durante la onda. */
        var nk = E.expoOut(E.seg(t, p.start, p.rollDur));
        numRow.style.opacity = String(u.clamp(nk * 3, 0, 1));
        num.textContent = u.fmt(u.clamp(p.value, 0, 100) * nk, 0);

        /* Rótulo al final de la secuencia. */
        var lk = E.emphDecel(E.seg(t, p.start + lastDelay + p.dotDur + 0.4, 0.4));
        label.style.opacity = lk.toFixed(3);
        label.style.transform = 'translateY(' + ((1 - lk) * 0.8).toFixed(3) + 'em)';

        if (tOutAt !== Infinity) {
          var ok = E.seg(t, tOutAt - 0.3, 0.3);
          el.style.opacity = String(1 - E.emphAccel(ok));
        } else {
          el.style.opacity = '1';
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
