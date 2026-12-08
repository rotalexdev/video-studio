/**
 * data/bar-rise — A labeled bar grows to a percentage with an expo.out roll;
 * the percent counter rolls in sync with the same progress. Anchored near the
 * bottom of the stage, aligned left or right.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'data/bar-rise',
    title: 'Bar Rise',
    category: 'data',
    layer: 'data',
    intent: 'Grow a bar to a percentage while the VO states the figure.',
    params: {
      label: { type: 'string', default: 'Abandono en la semana 2' },
      percent: { type: 'number', default: 73, min: 0, max: 100 },
      caption: { type: 'string', default: '' },
      roll: { type: 'number', default: 1.2, min: 0.2 },
      align: { type: 'string', default: 'left', enum: ['left', 'right'] }
    },
    mount: function (stage, p) {
      var u = C.util;
      var E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);

      var box = document.createElement('div');
      box.style.position = 'absolute';
      box.style.left = '8cqw';
      box.style.right = '8cqw';
      box.style.bottom = '10cqh';
      el.appendChild(box);

      var row = document.createElement('div');
      row.style.display = 'flex';
      row.style.justifyContent = 'space-between';
      row.style.alignItems = 'baseline';
      row.style.marginBottom = '1.6cqh';

      var labelEl = document.createElement('div');
      labelEl.style.fontSize = '5cqw';
      labelEl.style.fontWeight = '700';
      labelEl.style.color = 'var(--md-sys-color-on-surface)';
      labelEl.textContent = p.label;

      var pctEl = document.createElement('div');
      pctEl.style.fontSize = '7cqw';
      pctEl.style.fontWeight = '800';
      pctEl.style.color = 'var(--md-sys-color-primary)';
      pctEl.style.fontVariantNumeric = 'tabular-nums';
      pctEl.textContent = '0%';

      row.appendChild(labelEl);
      row.appendChild(pctEl);
      box.appendChild(row);

      var track = document.createElement('div');
      track.style.height = '2.6cqw';
      track.style.background = 'var(--md-sys-color-surface-container-high)';
      track.style.borderRadius = '999px';
      track.style.overflow = 'hidden';

      var fill = document.createElement('div');
      fill.style.height = '100%';
      fill.style.width = '0%';
      fill.style.background = 'var(--md-sys-color-primary)';
      fill.style.borderRadius = 'inherit';
      track.appendChild(fill);
      box.appendChild(track);

      if (p.caption) {
        var cap = document.createElement('div');
        cap.style.marginTop = '1.4cqh';
        cap.style.fontSize = '3.6cqw';
        cap.style.color = 'var(--md-sys-color-on-surface-variant)';
        cap.style.textAlign = p.align;
        cap.style.opacity = '0';
        cap.textContent = p.caption;
        box.appendChild(cap);
        box._cap = cap;
      }

      function paint(t) {
        var k = E.expoOut(u.clamp(t / p.roll, 0, 1));
        fill.style.width = (p.percent * k).toFixed(2) + '%';
        pctEl.textContent = Math.round(p.percent * k) + '%';
        if (box._cap) box._cap.style.opacity = String(u.smooth(t, p.roll, p.roll + 0.4));
      }
      return { el: el, seek: paint };
    }
  });
})(window.CueLib);
