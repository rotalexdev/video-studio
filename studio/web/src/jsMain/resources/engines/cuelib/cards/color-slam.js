/**
 * transition/color-slam — Latigazo de color de marca entre beats.
 *
 * Un overlay en primary (o en inverse-surface para variante oscura) barre la
 * pantalla con clip-path inset y emphasized-accelerate (0.22s); sobre el
 * color aterriza una palabra en Anton con resorte `snap` y TRACKING que se
 * cierra (0.18em -> 0.02em, expo.out): la palabra "aprieta" mientras entra.
 * Aguanta y sale barriendo hacia el lado opuesto, dejando el plano limpio.
 *
 * Es la card de los pattern interrupts: corta el ritmo, marca un capítulo o
 * un número ("SEMANA 2"), y desaparece sin dejar rastro.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'transition/color-slam',
    title: 'Color Slam',
    category: 'transition',
    layer: 'transition',
    intent: 'Slam a brand-color wipe across the frame with a tracking-in word, to punctuate between beats.',
    params: {
      word: { type: 'string', default: 'SEMANA 2' },
      variant: { type: 'string', default: 'primary', enum: ['primary', 'dark'] },
      direction: { type: 'string', default: 'left', enum: ['left', 'right'] },
      wipeIn: { type: 'number', default: 0.22, min: 0.08 },
      wipeOut: { type: 'number', default: 0.3, min: 0.1 },
      size: { type: 'number', default: 0, min: 0 }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);

      var overlay = document.createElement('div');
      u.fill(overlay);
      overlay.style.background = p.variant === 'dark'
        ? 'var(--md-sys-color-inverse-surface)'
        : 'var(--md-sys-color-primary)';
      el.appendChild(overlay);

      var inner = document.createElement('div');
      inner.style.position = 'absolute';
      inner.style.inset = '0';
      inner.style.display = 'flex';
      inner.style.alignItems = 'center';
      inner.style.justifyContent = 'center';
      inner.style.padding = '6cqw';
      el.appendChild(inner);

      var word = document.createElement('div');
      word.style.fontFamily = 'var(--cl-font-display)';
      var len = Math.max(3, String(p.word).length);
      var fs = p.size > 0 ? p.size : Math.min(20, 74 / (0.62 * len));
      word.style.fontSize = fs.toFixed(2) + 'cqw';
      word.style.lineHeight = '1.08';
      word.style.textTransform = 'uppercase';
      word.style.textAlign = 'center';
      word.style.color = p.variant === 'dark'
        ? 'var(--md-sys-color-inverse-primary)'
        : 'var(--md-sys-color-on-primary)';
      word.textContent = String(p.word).toUpperCase();
      inner.appendChild(word);

      var tOutAt = Infinity;

      function paint(t) {
        /* Wipe de entrada: desde `direction`, con emphasized-accelerate. */
        var inK = E.emphAccel(E.seg(t, 0, p.wipeIn));
        var outK = tOutAt === Infinity ? 0 : E.emphAccel(E.seg(t, tOutAt - p.wipeOut, p.wipeOut));
        var pct = (1 - inK + outK) * 100;
        if (p.direction === 'left') {
          overlay.style.clipPath = 'inset(0 ' + pct.toFixed(2) + '% 0 0)';
        } else {
          overlay.style.clipPath = 'inset(0 0 0 ' + pct.toFixed(2) + '%)';
        }
        overlay.style.opacity = (t >= tOutAt - p.wipeOut * 0.5 ? 1 : 1).toString();

        /* Palabra: aterriza con snap y tracking que se cierra. */
        var s = Math.min(1.1, E.spring('snap', t - p.wipeIn * 0.7));
        var track = (1 - E.expoOut(E.seg(t, p.wipeIn * 0.7, 0.35))) * 0.16;
        word.style.opacity = String(u.clamp(E.quadOut(E.seg(t, p.wipeIn * 0.6, 0.2)), 0, 1));
        word.style.transform = 'scale(' + (0.88 + 0.12 * s).toFixed(4) + ')';
        word.style.letterSpacing = (0.02 + track).toFixed(4) + 'em';

        /* Salida: la palabra se queda, el overlay barre. */
        if (outK > 0) {
          word.style.opacity = String(u.clamp(1 - outK * 1.4, 0, 1));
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
