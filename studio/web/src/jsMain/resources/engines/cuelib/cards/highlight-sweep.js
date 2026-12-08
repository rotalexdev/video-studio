/**
 * emphasis/highlight-sweep — A band of light sweeps across the stage to underline
 * a beat of the VO. Absolute position plus a cosine envelope 0->1->0 (soft at
 * both ends, single clean peak).
 */
(function (C) {
  'use strict';
  C.register({
    id: 'emphasis/highlight-sweep',
    title: 'Highlight Sweep',
    category: 'emphasis',
    layer: 'emphasis',
    intent: 'A band of light sweeps across the stage to underline a beat of the VO.',
    params: {
      direction: { type: 'string', default: 'left', enum: ['left', 'right'] },
      width: { type: 'number', default: 0.26, min: 0.05, max: 0.8 },
      start: { type: 'number', default: 0.25, min: 0 },
      end: { type: 'number', default: 1.6, min: 0.1 },
      peak: { type: 'number', default: 0.55, min: 0, max: 1 }
    },
    mount: function (stage, p) {
      var u = C.util;
      var el = document.createElement('div');
      el.style.position = 'absolute';
      el.style.top = '0';
      el.style.bottom = '0';
      el.style.width = (p.width * 100) + '%';
      el.style.background =
        'linear-gradient(90deg, transparent 0%, ' +
        'color-mix(in srgb, var(--md-sys-color-primary) 34%, transparent) 50%, transparent 100%)';
      el.style.opacity = '0';

      function paint(t) {
        var span = Math.max(0.01, p.end - p.start);
        var k = u.clamp((t - p.start) / span, 0, 1);
        var travel = k * (1 + p.width);
        var left = p.direction === 'right' ? 1 - travel : travel - p.width;
        el.style.left = (left * 100).toFixed(3) + '%';
        var env = (1 - Math.cos(2 * Math.PI * k)) / 2; /* cosine 0->1->0 */
        el.style.opacity = String(p.peak * env);
      }
      return { el: el, seek: paint };
    }
  });
})(window.CueLib);
