/**
 * narrative/list-pop — List items pop in one by one, synced to the VO; the most
 * recent item stays highlighted. Entry with backOut(1.4) plus a micro offset.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'narrative/list-pop',
    title: 'List Pop',
    category: 'narrative',
    layer: 'content',
    intent: 'Pop list items one by one while the VO walks through them.',
    params: {
      items: {
        type: 'string[]',
        default: ['Regla 1: cero excepciones', 'Regla 2: cuenta lo que duela', 'Regla 3: repite aunque aburra']
      },
      stagger: { type: 'number', default: 0.45, min: 0.1 },
      pop: { type: 'number', default: 0.3, min: 0.05 },
      size: { type: 'number', default: 5, min: 2 }
    },
    mount: function (stage, p) {
      var u = C.util;
      var E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);

      var inner = document.createElement('div');
      inner.style.position = 'absolute';
      inner.style.inset = '0';
      inner.style.display = 'flex';
      inner.style.flexDirection = 'column';
      inner.style.justifyContent = 'center';
      inner.style.gap = '3.4cqw';
      inner.style.padding = '8cqw';
      el.appendChild(inner);

      var rows = [];
      (p.items || []).forEach(function (text) {
        var row = document.createElement('div');
        row.style.display = 'flex';
        row.style.alignItems = 'center';
        row.style.gap = '3cqw';
        row.style.fontSize = p.size + 'cqw';
        row.style.fontWeight = '600';
        row.style.color = 'var(--md-sys-color-on-surface-variant)';
        row.style.opacity = '0';

        var bullet = document.createElement('div');
        bullet.style.width = '1.8cqw';
        bullet.style.height = '1.8cqw';
        bullet.style.borderRadius = '0.5cqw';
        bullet.style.background = 'var(--md-sys-color-outline-variant)';
        bullet.style.flex = '0 0 auto';

        var txt = document.createElement('div');
        txt.textContent = text;

        row.appendChild(bullet);
        row.appendChild(txt);
        inner.appendChild(row);
        rows.push({ row: row, bullet: bullet, txt: txt });
      });

      function paint(t) {
        var active = -1;
        for (var i = 0; i < rows.length; i++) {
          var at = i * p.stagger;
          if (t >= at) active = i;
          var k = u.clamp((t - at) / p.pop, 0, 1);
          var bk = E.backOut(k, 1.4);
          rows[i].row.style.opacity = String(u.clamp(bk, 0, 1));
          rows[i].row.style.transform = 'translateY(' + ((1 - bk) * 0.5).toFixed(3) + 'em)';
          var isActive = i === active;
          rows[i].bullet.style.background = isActive
            ? 'var(--md-sys-color-primary)'
            : 'var(--md-sys-color-outline-variant)';
          rows[i].txt.style.color = isActive
            ? 'var(--md-sys-color-on-surface)'
            : 'var(--md-sys-color-on-surface-variant)';
          rows[i].txt.style.fontWeight = isActive ? '700' : '600';
        }
      }
      return { el: el, seek: paint };
    }
  });
})(window.CueLib);
