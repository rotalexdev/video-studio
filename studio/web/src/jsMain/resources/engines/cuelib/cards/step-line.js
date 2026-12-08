/**
 * data/step-line — Protocolo de pasos numerados sobre una línea que crece.
 *
 * Coreografía:
 *   1. La línea vertical (outline) crece de arriba a abajo con expo.out —
 *      es la espina del protocolo.
 *   2. Cada paso entra con resorte `snap` escalonado; el círculo del número
 *      se RELLENA con un clip-path circular que crece desde el centro
 *      (surface-container-high -> primary), como una gota de tinta.
 *   3. El último paso usa tertiary para cerrar la lista con acento distinto.
 *
 * Colores: primary para pasos normales, tertiary para el último; números en
 * on-primary/on-tertiary (Anton), títulos en on-surface (Inter 700).
 */
(function (C) {
  'use strict';
  C.register({
    id: 'data/step-line',
    title: 'Step Line',
    category: 'data',
    layer: 'data',
    intent: 'Grow a numbered step protocol down a line, each step springing in with an ink-wipe circle fill.',
    params: {
      title: { type: 'string', default: '' },
      steps: { type: 'string[]', default: ['Aparece todos los días', 'Cuenta lo que duela', 'Repite aunque aburra'] },
      stagger: { type: 'number', default: 0.55, min: 0.15 },
      lineDur: { type: 'number', default: 0.45, min: 0.1 },
      fillDur: { type: 'number', default: 0.3, min: 0.1 },
      size: { type: 'number', default: 4.8, min: 2.5 }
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
      inner.style.justifyContent = 'center';
      inner.style.padding = '10cqw';
      el.appendChild(inner);

      if (p.title) {
        var head = document.createElement('div');
        head.style.fontFamily = 'var(--cl-font-display)';
        head.style.fontSize = (p.size * 1.9) + 'cqw';
        head.style.color = 'var(--md-sys-color-on-surface)';
        head.style.letterSpacing = '0.02em';
        head.style.textTransform = 'uppercase';
        head.style.marginBottom = '4cqh';
        head.style.opacity = '0';
        head.textContent = p.title;
        inner.appendChild(head);
      }

      var steps = p.steps;
      var n = steps.length;
      var rowH = 13; /* cqh por paso */
      var wrap = document.createElement('div');
      wrap.style.position = 'relative';
      wrap.style.height = (n * rowH) + 'cqh';
      inner.appendChild(wrap);

      /* Espina vertical. */
      var spine = document.createElement('div');
      spine.style.position = 'absolute';
      spine.style.left = '5.1cqw';
      spine.style.top = '5.5cqh';
      spine.style.bottom = '5.5cqh';
      spine.style.width = '0.4cqw';
      spine.style.borderRadius = '999px';
      spine.style.background = 'var(--md-sys-color-outline-variant)';
      spine.style.transformOrigin = 'top center';
      spine.style.transform = 'scaleY(0)';
      wrap.appendChild(spine);

      var rows = [];
      for (var i = 0; i < n; i++) {
        var row = document.createElement('div');
        row.style.position = 'absolute';
        row.style.top = (i * rowH) + 'cqh';
        row.style.left = '0';
        row.style.right = '0';
        row.style.height = rowH + 'cqh';
        row.style.display = 'flex';
        row.style.alignItems = 'center';
        row.style.gap = '3.4cqw';
        row.style.opacity = '0';
        row.style.transform = 'translateY(1.2em) scale(0.92)';
        wrap.appendChild(row);

        /* Círculo con relleno por clip-path. */
        var cell = document.createElement('div');
        cell.style.position = 'relative';
        cell.style.width = '10.4cqw';
        cell.style.height = '10.4cqw';
        cell.style.flexShrink = '0';
        var base = document.createElement('div');
        u.fill(base);
        base.style.borderRadius = '50%';
        base.style.background = 'var(--md-sys-color-surface-container-high)';
        base.style.border = '0.28cqw solid var(--md-sys-color-outline)';
        cell.appendChild(base);
        var fill = document.createElement('div');
        u.fill(fill);
        fill.style.borderRadius = '50%';
        fill.style.background = (i === n - 1)
          ? 'var(--md-sys-color-tertiary)'
          : 'var(--md-sys-color-primary)';
        fill.style.clipPath = 'circle(0% at 50% 50%)';
        cell.appendChild(fill);
        var num = document.createElement('div');
        u.fill(num);
        num.style.display = 'flex';
        num.style.alignItems = 'center';
        num.style.justifyContent = 'center';
        num.style.fontFamily = 'var(--cl-font-display)';
        num.style.fontSize = '4.6cqw';
        num.style.color = (i === n - 1) ? 'var(--md-sys-color-on-tertiary)' : 'var(--md-sys-color-on-primary)';
        num.textContent = String(i + 1).padStart(2, '0');
        cell.appendChild(num);
        row.appendChild(cell);

        var txt = document.createElement('div');
        txt.style.fontFamily = 'var(--cl-font-body)';
        txt.style.fontSize = p.size + 'cqw';
        txt.style.fontWeight = '700';
        txt.style.color = 'var(--md-sys-color-on-surface)';
        txt.style.lineHeight = '1.25';
        txt.textContent = steps[i];
        row.appendChild(txt);

        rows.push({ row: row, fill: fill, base: base });
      }

      var tOutAt = Infinity;

      function paint(t) {
        var headEl = p.title ? inner.children[0] : null;
        if (headEl) {
          var hk = E.emphDecel(E.seg(t, 0.05, 0.4));
          headEl.style.opacity = hk.toFixed(3);
          headEl.style.transform = 'translateY(' + ((1 - hk) * 0.6).toFixed(3) + 'em)';
        }

        spine.style.transform = 'scaleY(' + E.expoOut(E.seg(t, 0.12, p.lineDur)).toFixed(4) + ')';

        for (var i = 0; i < rows.length; i++) {
          var at = 0.3 + i * p.stagger;
          var s = Math.min(1.1, E.spring('snap', t - at));
          var r = rows[i];
          r.row.style.opacity = String(u.clamp(E.quadOut(E.seg(t, at, 0.24)), 0, 1));
          r.row.style.transform = 'translateY(' + ((1 - s) * 1.2).toFixed(3) + 'em) scale(' + (0.92 + 0.08 * s).toFixed(4) + ')';
          /* Gota de tinta: el relleno empieza apenas aterrizó el paso. */
          var fk = E.expoOut(E.seg(t, at + 0.16, p.fillDur));
          r.fill.style.clipPath = 'circle(' + (fk * 150).toFixed(1) + '% at 50% 50%)';
        }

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
