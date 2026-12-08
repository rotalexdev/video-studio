/**
 * host/side-panel — Person box on one side (keyed video mounts here via
 * hostMount) and a panel with a title + bullet points on the other side.
 * The panel slides in; points pop with backOut(1.4), staggered after it settles.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'host/side-panel',
    title: 'Side Panel',
    category: 'host',
    layer: 'host',
    intent: 'Person on one side, title + bullet points on the other.',
    params: {
      title: { type: 'string', default: '3 reglas' },
      points: {
        type: 'string[]',
        default: ['Entrena aunque no quieras', 'Mide solo lo esencial', 'Repite hasta que aburra']
      },
      side: { type: 'string', default: 'left', enum: ['left', 'right'] },
      width: { type: 'number', default: 0.42, min: 0.25, max: 0.7 },
      rise: { type: 'number', default: 0.5, min: 0.1 }
    },
    mount: function (stage, p) {
      var u = C.util;
      var E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);

      var isLeft = p.side === 'left';

      /* Person box on the opposite edge. */
      var hostMount = document.createElement('div');
      hostMount.style.position = 'absolute';
      hostMount.style.bottom = '0';
      hostMount.style.width = '50%';
      hostMount.style.height = '88%';
      hostMount.style[isLeft ? 'right' : 'left'] = '0';
      hostMount.style.opacity = '0';
      el.appendChild(hostMount);

      /* Panel on the declared side. */
      var panel = document.createElement('div');
      panel.style.position = 'absolute';
      panel.style.top = '50%';
      panel.style.width = (p.width * 100) + '%';
      panel.style[isLeft ? 'left' : 'right'] = '4cqw';
      panel.style.background = 'var(--md-sys-color-surface-container)';
      panel.style.border = '1px solid var(--md-sys-color-outline-variant)';
      panel.style.borderRadius = '4cqw';
      panel.style.padding = '5cqw';

      var title = document.createElement('div');
      title.style.fontSize = '4.6cqw';
      title.style.fontWeight = '800';
      title.style.color = 'var(--md-sys-color-primary)';
      title.style.marginBottom = '2.4cqh';
      title.textContent = p.title;
      panel.appendChild(title);

      var rows = [];
      (p.points || []).forEach(function (text) {
        var row = document.createElement('div');
        row.style.display = 'flex';
        row.style.alignItems = 'center';
        row.style.gap = '2.6cqw';
        row.style.marginBottom = '2cqh';
        row.style.opacity = '0';

        var dash = document.createElement('div');
        dash.style.width = '2.4cqw';
        dash.style.height = '0.55cqw';
        dash.style.borderRadius = '999px';
        dash.style.background = 'var(--md-sys-color-primary)';
        dash.style.flex = '0 0 auto';

        var txt = document.createElement('div');
        txt.style.fontSize = '3.6cqw';
        txt.style.lineHeight = '1.4';
        txt.style.color = 'var(--md-sys-color-on-surface)';
        txt.textContent = text;

        row.appendChild(dash);
        row.appendChild(txt);
        panel.appendChild(row);
        rows.push(row);
      });
      el.appendChild(panel);

      function paint(t) {
        var k = u.ease.outCubic(t / p.rise);
        var sign = isLeft ? -1 : 1;
        panel.style.transform = 'translateY(-50%) translateX(' + (sign * (1 - k) * 130).toFixed(2) + '%)';
        panel.style.opacity = String(Math.max(0, Math.min(1, k * 1.6)));
        hostMount.style.opacity = String(u.clamp(k, 0, 1));
        for (var i = 0; i < rows.length; i++) {
          var e0 = p.rise + 0.15 + i * 0.18;
          var pk = E.backOut(u.clamp((t - e0) / 0.25, 0, 1), 1.4);
          rows[i].style.opacity = String(u.clamp(pk, 0, 1));
          rows[i].style.transform = 'translateY(' + ((1 - pk) * 0.4).toFixed(3) + 'em)';
        }
      }
      return { el: el, seek: paint, hostMount: hostMount };
    }
  });
})(window.CueLib);
