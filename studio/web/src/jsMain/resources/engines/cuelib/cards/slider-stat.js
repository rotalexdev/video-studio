/**
 * data/slider-stat — Slider M3 que encuentra el valor: el thumb recorre el
 * track hasta el dato mientras un marcador "promedio" espera en el track.
 *
 * Ocasión narrativa: comparar al espectador contra la mayoría. "El promedio
 * abandona acá; vos podés llegar hasta acá." El gesto de búsqueda del thumb
 * (con leve desaceleración emphasized) es la metáfora visual de la frase.
 *
 * Secuencia:
 *   1. Track y stops entran con la fila (fade + rise, emphDecel).
 *   2. El número grande (display de marca) cuenta con expo.out mientras el
 *      thumb y el fill del slider M3 siguen el MISMO progreso (el valor que
 *      muestra el número es exactamente la posición del thumb en cada frame).
 *   3. Cuando el thumb CRUZA el marcador (t según proporción), el chip del
 *      marcador hace un pop (spring pop) y su color pasa a primary: el beat
 *      "el promedio quedó atrás" queda sellado.
 *   4. La etiqueta cierra con emphDecel; salida contra el tOut real.
 *
 * El marcador es un chip M3 anclado al track por la misma fracción que el
 * marcador representa: posición calculada, no ojo.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'data/slider-stat',
    title: 'Slider Stat',
    category: 'data',
    layer: 'data',
    intent: 'A slider thumb finds the stat while a "average" marker waits on the track; crossing it is the beat.',
    requires: ['m3kit'],
    params: {
      value: { type: 'number', default: 73 },
      marker: { type: 'number', default: 40 },
      markerLabel: { type: 'string', default: 'promedio' },
      label: { type: 'string', default: 'donde la mayoría se detiene' },
      start: { type: 'number', default: 0.3 },
      dur: { type: 'number', default: 1.3 },
      size: { type: 'number', default: 3.2, min: 1.5 }
    },
    mount: function (stage, p) {
      if (!window.M3Kit) throw new Error('[slider-stat] requiere m3kit (m3/vendor/mcu.iife.js + m3/m3kit.js)');
      var u = C.util, E = C.Ease, M = window.M3Kit;

      var el = document.createElement('div');
      u.fill(el);
      el.style.display = 'flex';
      el.style.flexDirection = 'column';
      el.style.alignItems = 'center';
      el.style.justifyContent = 'center';
      el.style.gap = '2.6cqh';
      el.style.padding = '9cqw';

      var scale = document.createElement('div');
      scale.style.fontSize = p.size + 'cqw';
      scale.style.width = '100%';
      scale.style.maxWidth = '23em';
      scale.style.display = 'flex';
      scale.style.flexDirection = 'column';
      scale.style.gap = '1.4em';
      scale.style.opacity = '0';
      el.appendChild(scale);

      /* Número que cuenta. */
      var num = document.createElement('div');
      num.style.fontFamily = 'var(--cl-font-display)';
      num.style.fontSize = '2.6em';
      num.style.lineHeight = '1.04';
      num.style.color = 'var(--md-sys-color-on-surface)';
      num.style.textAlign = 'center';
      num.style.opacity = '0';
      scale.appendChild(num);

      /* Zona del slider con marcador anclado. */
      var zone = document.createElement('div');
      zone.style.position = 'relative';
      zone.style.width = '100%';
      scale.appendChild(zone);

      var slider = M.slider({ value: 0 });
      slider.el.style.width = '100%';
      zone.appendChild(slider.el);

      var chip = M.chip({ label: p.markerLabel });
      chip.el.style.position = 'absolute';
      chip.el.style.bottom = '1.6em';
      chip.el.style.transform = 'translateX(-50%)';
      chip.el.style.opacity = '0';
      zone.appendChild(chip.el);

      var lab = document.createElement('div');
      lab.style.font = 'var(--md-sys-typescale-body-large)';
      lab.style.letterSpacing = 'var(--md-sys-typescale-body-large-letter-spacing)';
      lab.style.color = 'var(--md-sys-color-on-surface-variant)';
      lab.style.textAlign = 'center';
      lab.textContent = p.label;
      lab.style.opacity = '0';
      scale.appendChild(lab);

      var tOutAt = Infinity;

      function paint(t) {
        var fade = E.emphDecel(E.seg(t, 0.02, 0.32));
        scale.style.opacity = fade.toFixed(3);

        /* Progreso del thumb: emphasized, con arranque levemente retardado. */
        var k = E.emphasized(E.seg(t, p.start, p.dur));
        var frac = p.value / 100;
        slider.set(p.value * k);

        /* Número: cuenta exactamente el valor del thumb (misma fracción). */
        num.textContent = u.fmt(p.value * k, Number(p.value) % 1 ? 1 : 0);
        num.style.opacity = (k > 0.02 ? 1 : 0).toFixed(2);

        /* Marcador: aparece apenas arranca el recorrido. */
        var mk = E.spring('pop', E.seg(t, p.start - 0.05, 0.5));
        chip.el.style.opacity = String(u.clamp(mk * 2, 0, 1));
        chip.el.style.left = (p.marker).toFixed(2) + '%';
        /* El pop del cruce: cuando el progreso pasa la fracción del marcador. */
        var crossed = (p.value * k) >= p.marker;
        var pulse = crossed ? Math.sin(Math.PI * u.clamp((t - p.start - (p.marker / (p.value || 1)) * p.dur) / 0.4, 0, 1)) : 0;
        chip.set(crossed);
        chip.el.style.transform = 'translateX(-50%) scale(' + (1 + 0.14 * pulse).toFixed(4) + ')';

        /* Etiqueta de cierre. */
        var lk = E.emphDecel(E.seg(t, p.start + p.dur + 0.1, 0.4));
        lab.style.opacity = lk.toFixed(3);
        lab.style.transform = 'translateY(' + ((1 - lk) * 0.5).toFixed(3) + 'em)';

        /* Salida. */
        if (tOutAt !== Infinity) {
          var ok = E.seg(t, tOutAt - 0.3, 0.3);
          if (ok > 0) {
            scale.style.opacity = String(u.clamp(fade * (1 - ok), 0, 1));
            scale.style.transform = 'translateY(' + (E.emphAccel(ok) * 1.2).toFixed(3) + 'em)';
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
