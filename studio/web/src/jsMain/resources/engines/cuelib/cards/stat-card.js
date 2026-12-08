/**
 * data/stat-card — Tarjeta de dato estilo M3: chip de contexto, número
 * gigante con delta y barra de progreso lineal M3 (track + gap + stop dot).
 *
 * Ocasión narrativa: la VO nombra un dato ("el 73% abandona...") y la card
 * aterriza la cifra con contexto. Es la card "seria" para datos: superficie
 * elevada (elevation level1), sin gritar, con la métrica exacta del spec
 * (radio 12dp, progreso de 4dp con stop dot).
 *
 * Secuencia coreografiada:
 *   1. La tarjeta entra con resorte glide (crítico, sin overshoot: es una
 *      superficie, no un juguete) + fade emphasized-decelerate.
 *   2. El chip de contexto entra primero (0.2s después), label-large.
 *   3. El número cuenta con expo.out sobre valor escalado (misma técnica de
 *      counter-roll para evitar el salto del redondeo) y el delta entra con
 *      spring pop (8.4% overshoot): up -> tertiary, down -> error.
 *   4. La barra M3 se llena con emphasized (la curva de contenedores que
 *      crecen) sincronizada con el conteo; el stop dot viaja con el gap.
 *   5. Salida: la tarjeta cae levemente y se apaga contra el tOut real.
 *
 * Los componentes (chip, barra) son de m3kit: el wrapper setea fontSize en
 * cqw y TODO escala proporcional con el frame.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'data/stat-card',
    title: 'Stat Card',
    category: 'data',
    layer: 'data',
    intent: 'Land a stat with context: chip, big number, delta pill and an M3 progress bar filling to it.',
    requires: ['m3kit'],
    params: {
      value: { type: 'number', default: 73 },
      suffix: { type: 'string', default: '%' },
      label: { type: 'string', default: 'abandona en la semana 2' },
      chip: { type: 'string', default: 'DATO' },
      delta: { type: 'string', default: '+8 pts' },
      deltaDir: { type: 'string', default: 'up' },
      progress: { type: 'number', default: 0.73 },
      fillAt: { type: 'number', default: 0.35 },
      fillDur: { type: 'number', default: 1.1 },
      size: { type: 'number', default: 3.4, min: 1.5 }
    },
    mount: function (stage, p) {
      if (!window.M3Kit) throw new Error('[stat-card] requiere m3kit (m3/vendor/mcu.iife.js + m3/m3kit.js)');
      var u = C.util, E = C.Ease, M = window.M3Kit;

      var el = document.createElement('div');
      u.fill(el);
      el.style.display = 'flex';
      el.style.alignItems = 'center';
      el.style.justifyContent = 'center';
      el.style.padding = '8cqw';

      /* Wrapper de escala: los componentes M3 viven en em. */
      var scale = document.createElement('div');
      scale.style.fontSize = p.size + 'cqw';
      scale.style.width = '100%';
      scale.style.maxWidth = '21em'; /* ~72cqw */
      scale.style.opacity = '0';
      el.appendChild(scale);

      var card = M.card({ variant: 'elevated', pad: 1.75 });
      card.style.display = 'flex';
      card.style.flexDirection = 'column';
      card.style.gap = '1.1em';
      scale.appendChild(card);

      /* Fila superior: chip de contexto + delta. */
      var top = document.createElement('div');
      top.style.display = 'flex';
      top.style.alignItems = 'center';
      top.style.justifyContent = 'space-between';
      top.style.gap = '0.75em';
      card.appendChild(top);

      /* Chip de contexto: estilo assist (sin check: el check es de filter). */
      var chip = M.chip({ label: p.chip });
      top.appendChild(chip.el);

      var delta = document.createElement('span');
      delta.style.display = 'inline-flex';
      delta.style.alignItems = 'center';
      delta.style.gap = '0.3em';
      delta.style.padding = '0.25em 0.7em';
      delta.style.borderRadius = '999px';
      var up = String(p.deltaDir).toLowerCase() !== 'down';
      delta.style.background = up ? 'var(--md-sys-color-tertiary-container)' : 'var(--md-sys-color-error-container)';
      delta.style.color = up ? 'var(--md-sys-color-on-tertiary-container)' : 'var(--md-sys-color-on-error-container)';
      delta.style.font = 'var(--md-sys-typescale-label-large)';
      delta.appendChild(M.icon(up ? 'north' : 'south'));
      delta.appendChild(document.createTextNode(String(p.delta)));
      delta.style.opacity = '0';
      top.appendChild(delta);

      /* Número gigante (display de marca) + sufijo. */
      var numRow = document.createElement('div');
      numRow.style.display = 'flex';
      numRow.style.alignItems = 'baseline';
      numRow.style.gap = '0.15em';
      numRow.style.fontFamily = 'var(--cl-font-display)';
      numRow.style.fontSize = '3.1em';
      numRow.style.lineHeight = '1.02';
      numRow.style.color = 'var(--md-sys-color-on-surface)';
      var num = document.createElement('span');
      var suf = document.createElement('span');
      suf.style.fontSize = '0.55em';
      suf.style.color = 'var(--md-sys-color-primary)';
      suf.textContent = p.suffix;
      numRow.appendChild(num); numRow.appendChild(suf);
      card.appendChild(numRow);

      /* Progreso lineal M3 (track + barra + stop dot). */
      var prog = M.progress({ value: 0 });
      prog.el.style.width = '100%';
      card.appendChild(prog.el);

      /* Etiqueta de apoyo. */
      var lab = document.createElement('div');
      lab.style.font = 'var(--md-sys-typescale-body-medium)';
      lab.style.color = 'var(--md-sys-color-on-surface-variant)';
      lab.style.letterSpacing = 'var(--md-sys-typescale-body-medium-letter-spacing)';
      lab.textContent = p.label;
      lab.style.opacity = '0';
      card.appendChild(lab);

      var tOutAt = Infinity;

      function paint(t) {
        /* Tarjeta: glide (crítico) sobre scale 0.94->1, fade emphDecel. */
        var g = E.spring('glide', E.seg(t, 0.02, 0.5));
        var fade = E.emphDecel(E.seg(t, 0.02, 0.32));
        scale.style.opacity = fade.toFixed(3);
        scale.style.transform = 'scale(' + (0.94 + 0.06 * g).toFixed(4) + ') translateY(' + ((1 - g) * 1.2).toFixed(3) + 'em)';

        /* Chip: entra con el fade de la tarjeta (es parte de la superficie). */

        /* Número: rueda sobre valor escalado (evita saltos de redondeo). */
        var roll = E.expoOut(E.seg(t, 0.18, 0.95));
        num.textContent = u.fmt(p.value * roll, Number(p.value) % 1 ? 1 : 0);
        numRow.style.opacity = (roll > 0.02 ? 1 : 0).toFixed(2);

        /* Delta: spring pop DESPUÉS de aterrizar el número. */
        var dk = E.spring('pop', E.seg(t, 0.95, 0.55));
        delta.style.opacity = String(u.clamp(dk * 2, 0, 1));
        delta.style.transform = 'scale(' + (0.6 + 0.4 * dk).toFixed(4) + ')';

        /* Barra M3: emphasized, sincronizada con el conteo. */
        var fk = E.emphasized(E.seg(t, p.fillAt, p.fillDur));
        prog.set(p.progress * fk);

        /* Etiqueta: entra cuando la barra ya se nota. */
        var lk = E.emphDecel(E.seg(t, p.fillAt + 0.25, 0.4));
        lab.style.opacity = lk.toFixed(3);
        lab.style.transform = 'translateY(' + ((1 - lk) * 0.4).toFixed(3) + 'em)';

        /* Salida: cae y se apaga en los últimos 0.32s del cue. */
        if (tOutAt !== Infinity) {
          var ok = E.seg(t, tOutAt - 0.32, 0.32);
          if (ok > 0) {
            scale.style.opacity = String(u.clamp(fade * (1 - ok), 0, 1));
            scale.style.transform = 'scale(' + (0.94 + 0.06 * g).toFixed(4) + ') translateY(' + (E.emphAccel(ok) * 1.1).toFixed(3) + 'em)';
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
