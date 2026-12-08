/**
 * bg/quiet-stage — Escenario silencioso: wash radial de color de marca,
 * grano de película sutil (feTurbulence, seed fijo) y viñeta suave.
 *
 * Es la capa de atmósfera que hace que las demás cards no floten sobre un
 * fondo plano. Todo respira MUY sutilmente (drift de 0.6cqh en 9s) para que
 * el plano se sienta vivo sin distraer del VO. Nunca compite: la fuerza del
 * wash se limita con `wash` (0..1) y el grano queda al 4% de opacidad.
 *
 * Colores: solo var(--md-sys-color-*); el wash usa color-mix sobre primary.
 * Requisitos de fondo: funciona igual sobre surface claro u oscuro.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'bg/quiet-stage',
    title: 'Quiet Stage',
    category: 'bg',
    layer: 'bg',
    intent: 'Set a calm brand-washed stage with film grain and a soft vignette so cards do not float on a flat background.',
    params: {
      wash: { type: 'number', default: 0.7, min: 0, max: 1 },
      grain: { type: 'boolean', default: true },
      vignette: { type: 'boolean', default: true },
      drift: { type: 'boolean', default: true },
      fadeIn: { type: 'number', default: 0.5, min: 0.05 }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);

      /* Wash radial: luz de marca cayendo desde arriba-centro. */
      var washEl = document.createElement('div');
      u.fill(washEl);
      var mix = Math.round(p.wash * 16); /* % de primary en el mix */
      washEl.style.background =
        'radial-gradient(64% 44% at 50% 14%, color-mix(in oklab, var(--md-sys-color-primary) ' + mix + '%, transparent) 0%, transparent 100%), ' +
        'radial-gradient(50% 36% at 84% 88%, color-mix(in oklab, var(--md-sys-color-tertiary) ' + Math.round(mix * 0.6) + '%, transparent) 0%, transparent 100%)';
      washEl.style.opacity = '0';
      el.appendChild(washEl);

      /* Grano: SVG feTurbulence inline, seed fijo -> mismo grano siempre. */
      if (p.grain) {
        var svg = '<svg xmlns="http://www.w3.org/2000/svg" width="240" height="240">' +
          '<filter id="g"><feTurbulence type="fractalNoise" baseFrequency="0.9" numOctaves="2" seed="7" stitchTiles="stitch"/>' +
          '<feColorMatrix type="saturate" values="0"/></filter>' +
          '<rect width="240" height="240" filter="url(#g)" opacity="0.55"/></svg>';
        var grainEl = document.createElement('div');
        u.fill(grainEl);
        grainEl.style.backgroundImage = 'url("data:image/svg+xml,' + encodeURIComponent(svg) + '")';
        grainEl.style.backgroundRepeat = 'repeat';
        grainEl.style.backgroundSize = '240px 240px';
        grainEl.style.opacity = '0.05';
        grainEl.style.mixBlendMode = 'overlay';
        el.appendChild(grainEl);
      }

      /* Viñeta: cae hacia los bordes, nunca tapa el centro. */
      if (p.vignette) {
        var vg = document.createElement('div');
        u.fill(vg);
        vg.style.background = 'radial-gradient(120% 120% at 50% 46%, transparent 58%, color-mix(in oklab, var(--md-sys-color-shadow) 20%, transparent) 100%)';
        el.appendChild(vg);
      }

      var wobbleAmp = p.drift ? 0.6 : 0;
      var tOutAt = Infinity;

      function paint(t) {
        /* Entrada del wash con emphasized-decelerate; salida contra el tOut real. */
        var kIn = E.seg(t, 0, p.fadeIn, E.emphDecel);
        var kOut = tOutAt === Infinity ? 0 : E.seg(t, tOutAt - 0.3, 0.3);
        washEl.style.opacity = String(u.clamp(Math.min(kIn, 1 - kOut), 0, 1));
        /* Drift respirado: seno puro, amplitud mínima, período largo. */
        if (wobbleAmp) {
          washEl.style.transform = 'translateY(' + (Math.sin(2 * Math.PI * t / 9) * wobbleAmp).toFixed(3) + 'cqh)';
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
