/**
 * data/counter-roll — Roll a number up to its final value while the VO mentions
 * it. expo.out roll over the scaled value (fast blur, no visible rounding jump),
 * a small settle pop, then the label enters with M3 emphasized-decelerate.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'data/counter-roll',
    title: 'Counter Roll',
    category: 'data',
    layer: 'data',
    intent: 'Roll a number while the VO mentions it.',
    params: {
      value: { type: 'number', default: 73 },
      suffix: { type: 'string', default: '%' },
      prefix: { type: 'string', default: '' },
      decimals: { type: 'number', default: 0, min: 0, max: 4 },
      roll: { type: 'number', default: 1.4, min: 0.2 },
      size: { type: 'number', default: 22, min: 4 },
      label: { type: 'string', default: '' }
    },
    mount: function (stage, p) {
      var u = C.util;
      var E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);
      el.style.display = 'flex';
      el.style.flexDirection = 'column';
      el.style.alignItems = 'center';
      el.style.justifyContent = 'center';
      el.style.gap = '2cqh';
      el.style.textAlign = 'center';

      var num = document.createElement('div');
      num.style.display = 'flex';
      num.style.alignItems = 'baseline';
      num.style.gap = '0.4cqw';
      num.style.fontSize = p.size + 'cqw';
      num.style.fontWeight = '800';
      num.style.lineHeight = '1';
      num.style.fontVariantNumeric = 'tabular-nums';

      var val = document.createElement('span');
      val.style.color = 'var(--md-sys-color-primary)';
      val.textContent = p.prefix + u.fmt(0, p.decimals);

      var suf = document.createElement('span');
      suf.style.color = 'var(--md-sys-color-on-surface-variant)';
      suf.style.fontSize = '0.45em';
      suf.style.fontWeight = '700';
      suf.textContent = p.suffix;
      num.appendChild(val);
      num.appendChild(suf);
      el.appendChild(num);

      var label = null;
      if (p.label) {
        label = document.createElement('div');
        label.style.fontSize = '4.2cqw';
        label.style.fontWeight = '600';
        label.style.color = 'var(--md-sys-color-on-surface-variant)';
        label.style.maxWidth = '80%';
        label.style.opacity = '0';
        label.textContent = p.label;
        el.appendChild(label);
      }

      function paint(t) {
        var k = E.expoOut(u.clamp(t / p.roll, 0, 1));
        val.textContent = p.prefix + u.fmt(p.value * k, p.decimals);
        var settle = 1 + 0.05 * Math.exp(-4 * Math.max(0, t - p.roll));
        num.style.transform = 'scale(' + settle.toFixed(4) + ')';
        if (label) label.style.opacity = String(E.emphDecel(u.clamp((t - p.roll - 0.1) / 0.35, 0, 1)));
      }
      return { el: el, seek: paint };
    }
  });
})(window.CueLib);
