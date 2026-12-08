/**
 * data/progress-ring — Anillo de progreso M3 (track + arco con gap + stop
 * dot) con el número en el centro y la etiqueta debajo.
 *
 * Ocasión narrativa: "casi el 90% de la gente no llega al mes". El anillo
 * comunica proporción sin barras: más calmo que un counter-roll gigante,
 * ideal cuando el dato es una fracción de un todo.
 *
 * Detalles del spec M3 que respeta el anillo de m3kit:
 *   - trazo 8% del viewBox, track en surface-container-highest,
 *   - arco activo con extremos redondeados que arranca a las 12,
 *   - gap fijo y stop dot que viaja con el fin del arco.
 *
 * Secuencia:
 *   1. El anillo escala 0.85->1 con spring snap (1.5% overshoot: presencia
 *      firme) + fade emphasized-decelerate.
 *   2. El arco se dibuja con emphasized (curva de contenedores que crecen)
 *      mientras el número central cuenta con expo.out, sincronizados sobre
 *      el mismo progreso: el número ES el valor del arco en cada frame.
 *   3. Al completar, una micro-pulso del anillo (scale 1->1.03->1, seno
 *      medio) marca el beat; la etiqueta sube con emphDecel después.
 *   4. Salida: se apaga y contrae contra el tOut real.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'data/progress-ring',
    title: 'Progress Ring',
    category: 'data',
    layer: 'data',
    intent: 'Show a fraction of a whole as an M3 progress ring with the number living in the center.',
    requires: ['m3kit'],
    params: {
      value: { type: 'number', default: 73 },
      suffix: { type: 'string', default: '%' },
      label: { type: 'string', default: 'llega al mes 3' },
      start: { type: 'number', default: 0.25 },
      dur: { type: 'number', default: 1.2 },
      size: { type: 'number', default: 3.4, min: 1.5 }
    },
    mount: function (stage, p) {
      if (!window.M3Kit) throw new Error('[progress-ring] requiere m3kit (m3/vendor/mcu.iife.js + m3/m3kit.js)');
      var u = C.util, E = C.Ease, M = window.M3Kit;

      var el = document.createElement('div');
      u.fill(el);
      el.style.display = 'flex';
      el.style.flexDirection = 'column';
      el.style.alignItems = 'center';
      el.style.justifyContent = 'center';
      el.style.gap = '2.2cqh';
      el.style.padding = '8cqw';

      /* Wrapper de escala (los em del anillo se vuelven cqw). */
      var scale = document.createElement('div');
      scale.style.fontSize = p.size + 'cqw';
      scale.style.display = 'flex';
      scale.style.flexDirection = 'column';
      scale.style.alignItems = 'center';
      scale.style.gap = '1.1em';
      scale.style.opacity = '0';
      el.appendChild(scale);

      var ring = M.ring({ value: 0 });
      var box = document.createElement('div');
      box.style.width = '9.5em';
      box.style.height = '9.5em';
      box.style.position = 'relative';
      box.appendChild(ring.el);
      scale.appendChild(box);

      var num = document.createElement('div');
      num.style.fontFamily = 'var(--cl-font-display)';
      num.style.fontSize = '2.3em';
      num.style.lineHeight = '1';
      num.style.color = 'var(--md-sys-color-on-surface)';
      var suf = document.createElement('span');
      suf.style.fontSize = '0.5em';
      suf.style.color = 'var(--md-sys-color-primary)';
      suf.textContent = p.suffix;
      num.appendChild(document.createTextNode(''));
      num.appendChild(suf);
      ring.center.appendChild(num);

      var lab = document.createElement('div');
      lab.style.font = 'var(--md-sys-typescale-title-medium)';
      lab.style.letterSpacing = 'var(--md-sys-typescale-title-medium-letter-spacing)';
      lab.style.color = 'var(--md-sys-color-on-surface-variant)';
      lab.textContent = p.label;
      lab.style.opacity = '0';
      scale.appendChild(lab);

      var tOutAt = Infinity;

      function paint(t) {
        /* Entrada: snap + fade. */
        var s = E.spring('snap', E.seg(t, 0.02, 0.6));
        var fade = E.emphDecel(E.seg(t, 0.02, 0.3));
        scale.style.opacity = fade.toFixed(3);
        scale.style.transform = 'scale(' + (0.85 + 0.15 * s).toFixed(4) + ')';

        /* Arco + número sobre el MISMO progreso determinista. */
        var k = E.emphasized(E.seg(t, p.start, p.dur));
        ring.set(k);
        num.firstChild.nodeValue = u.fmt(p.value * k, Number(p.value) % 1 ? 1 : 0);

        /* Micro-pulso al completar (seno medio, 0.55s, una vez). */
        var pulse = t > p.start + p.dur ? Math.sin(Math.PI * u.clamp((t - p.start - p.dur) / 0.55, 0, 1)) : 0;
        box.style.transform = 'scale(' + (1 + 0.03 * pulse).toFixed(4) + ')';

        /* Etiqueta: después del pulso. */
        var lk = E.emphDecel(E.seg(t, p.start + p.dur + 0.15, 0.4));
        lab.style.opacity = lk.toFixed(3);
        lab.style.transform = 'translateY(' + ((1 - lk) * 0.5).toFixed(3) + 'em)';

        /* Salida. */
        if (tOutAt !== Infinity) {
          var ok = E.seg(t, tOutAt - 0.3, 0.3);
          if (ok > 0) {
            scale.style.opacity = String(u.clamp(fade * (1 - ok), 0, 1));
            scale.style.transform = 'scale(' + (0.85 + 0.15 * s - 0.08 * E.emphAccel(ok)).toFixed(4) + ')';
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
