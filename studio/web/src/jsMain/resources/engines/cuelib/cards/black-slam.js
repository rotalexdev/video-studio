/**
 * transition/black-slam — Full-frame scrim slam: snap to black with a quadratic
 * ramp, hold, soft release. Pure opacity as a function of local t; typically a
 * short cue (0.5-0.8 s).
 */
(function (C) {
  'use strict';
  C.register({
    id: 'transition/black-slam',
    title: 'Black Slam',
    category: 'transition',
    layer: 'transition',
    intent: 'Slam to black and release to cut between beats.',
    params: {
      slamIn: { type: 'number', default: 0.22, min: 0.05 },
      fadeOut: { type: 'number', default: 0.3, min: 0.05 }
    },
    mount: function (stage, p) {
      var u = C.util;
      var E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);
      el.style.background = 'var(--md-sys-color-scrim)';
      el.style.opacity = '0';

      function paint(t) {
        var o;
        if (t < p.slamIn) {
          o = E.quadIn(t / p.slamIn);
        } else {
          o = 1 - u.ease.outCubic((t - p.slamIn) / p.fadeOut);
        }
        el.style.opacity = String(u.clamp(o, 0, 1));
      }
      return { el: el, seek: paint };
    }
  });
})(window.CueLib);
