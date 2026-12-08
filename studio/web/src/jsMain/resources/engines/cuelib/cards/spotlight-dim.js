/**
 * emphasis/spotlight-dim — Dim the frame around a spotlight zone to pull the eye
 * to one point. The dim is a radial gradient over the scrim token; the spotlight
 * enters with M3 emphasized-decelerate and breathes with a 2.4 s sine
 * (deterministic function of t).
 */
(function (C) {
  'use strict';
  C.register({
    id: 'emphasis/spotlight-dim',
    title: 'Spotlight Dim',
    category: 'emphasis',
    layer: 'emphasis',
    intent: 'Dim the frame around a spotlight zone to pull the eye to one point.',
    params: {
      x: { type: 'number', default: 0.5, min: 0, max: 1 },
      y: { type: 'number', default: 0.42, min: 0, max: 1 },
      radius: { type: 'number', default: 0.34, min: 0.05, max: 0.9 },
      dim: { type: 'number', default: 0.62, min: 0, max: 1 },
      fade: { type: 'number', default: 0.4, min: 0.05 }
    },
    mount: function (stage, p) {
      var u = C.util;
      var E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);
      el.style.opacity = '0';

      function paint(t) {
        var a = E.emphDecel(u.clamp(t / p.fade, 0, 1));
        var breathe = 1 + 0.012 * Math.sin(t * (2 * Math.PI / 2.4));
        var r = Math.max(2, p.radius * breathe * 100);
        var hard = Math.min(93, r + 3);
        el.style.background =
          'radial-gradient(circle at ' + (p.x * 100).toFixed(2) + '% ' + (p.y * 100).toFixed(2) + '%, ' +
          'transparent 0%, transparent ' + r.toFixed(2) + '%, var(--md-sys-color-scrim) ' + hard.toFixed(2) + '%)';
        el.style.opacity = String(u.clamp(a, 0, 1) * p.dim);
      }
      return { el: el, seek: paint };
    }
  });
})(window.CueLib);
