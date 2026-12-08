/**
 * host/lower-third — Person box (keyed video mounts here via hostMount) anchored
 * to the bottom edge plus a nameplate that slides in from the screen edge.
 * The keyed canvas is attached by keyed-host.js through CueLib.attachHost().
 */
(function (C) {
  'use strict';
  C.register({
    id: 'host/lower-third',
    title: 'Lower Third',
    category: 'host',
    layer: 'host',
    intent: 'Place the speaking person low on frame with a nameplate.',
    params: {
      name: { type: 'string', default: 'ALEX' },
      role: { type: 'string', default: 'Mentalidad Feroz' },
      side: { type: 'string', default: 'left', enum: ['left', 'right'] },
      boxWidth: { type: 'number', default: 0.62, min: 0.3, max: 0.9 },
      boxHeight: { type: 'number', default: 0.42, min: 0.2, max: 0.9 },
      rise: { type: 'number', default: 0.45, min: 0.1 }
    },
    mount: function (stage, p) {
      var u = C.util;
      var el = document.createElement('div');
      u.fill(el);

      var isLeft = p.side === 'left';

      /* Person box: the keyed video canvas fills this element. */
      var hostMount = document.createElement('div');
      hostMount.style.position = 'absolute';
      hostMount.style.bottom = '0';
      hostMount.style.width = (p.boxWidth * 100) + '%';
      hostMount.style.height = (p.boxHeight * 100) + '%';
      hostMount.style[isLeft ? 'left' : 'right'] = '0';
      hostMount.style.opacity = '0';
      hostMount.style.transformOrigin = isLeft ? 'bottom left' : 'bottom right';
      el.appendChild(hostMount);

      /* Nameplate beside the person box. */
      var plate = document.createElement('div');
      plate.style.position = 'absolute';
      plate.style.bottom = '4cqh';
      plate.style[isLeft ? 'left' : 'right'] = 'calc(' + (p.boxWidth * 100) + '% + 3cqw)';
      plate.style[isLeft ? 'right' : 'left'] = '4cqw';
      plate.style.display = 'flex';
      plate.style.alignItems = 'center';
      plate.style.gap = '2.6cqw';
      plate.style.background = 'var(--md-sys-color-primary-container)';
      plate.style.color = 'var(--md-sys-color-on-primary-container)';
      plate.style.borderRadius = '2cqw';
      plate.style.padding = '2.4cqw 3.4cqw';
      plate.style.overflow = 'hidden';

      var accent = document.createElement('div');
      accent.style.width = '0.9cqw';
      accent.style.alignSelf = 'stretch';
      accent.style.borderRadius = '999px';
      accent.style.background = 'var(--md-sys-color-primary)';
      plate.appendChild(accent);

      var textCol = document.createElement('div');
      var nameEl = document.createElement('div');
      nameEl.style.fontSize = '4.6cqw';
      nameEl.style.fontWeight = '800';
      nameEl.style.lineHeight = '1.15';
      nameEl.textContent = p.name;
      var roleEl = document.createElement('div');
      roleEl.style.fontSize = '3.2cqw';
      roleEl.style.fontWeight = '600';
      roleEl.style.opacity = '0.72';
      roleEl.textContent = p.role;
      textCol.appendChild(nameEl);
      textCol.appendChild(roleEl);
      plate.appendChild(textCol);
      el.appendChild(plate);

      function paint(t) {
        var k = u.ease.outCubic(t / p.rise);
        var sign = isLeft ? -1 : 1;
        plate.style.transform = 'translateX(' + (sign * (1 - k) * 130).toFixed(2) + '%)';
        plate.style.opacity = String(Math.max(0, Math.min(1, k * 1.6)));
        hostMount.style.opacity = String(u.clamp(k, 0, 1));
        hostMount.style.transform = 'scale(' + (0.94 + 0.06 * k).toFixed(4) + ')';
      }
      return { el: el, seek: paint, hostMount: hostMount };
    }
  });
})(window.CueLib);
