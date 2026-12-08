/**
 * text/word-rise — Kinetic caption: words rise and fade in one by one, synced
 * to the VO. Words wrapped in *asterisks* are highlighted with the primary
 * token color. Absolute t-driven per-word state.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'text/word-rise',
    title: 'Word Rise',
    category: 'text',
    layer: 'text',
    intent: 'Rise the caption word by word with the VO; *stars* highlight a word.',
    params: {
      text: { type: 'string', default: 'El problema no es la motivación. Es el *sistema*.' },
      stagger: { type: 'number', default: 0.14, min: 0.02 },
      wordRise: { type: 'number', default: 0.35, min: 0.05 },
      size: { type: 'number', default: 7, min: 2 },
      align: { type: 'string', default: 'center', enum: ['center', 'left', 'right'] }
    },
    mount: function (stage, p) {
      var u = C.util;
      var el = document.createElement('div');
      u.fill(el);

      var inner = document.createElement('div');
      inner.style.position = 'absolute';
      inner.style.inset = '0';
      inner.style.display = 'flex';
      inner.style.alignItems = 'center';
      inner.style.justifyContent = 'center';
      inner.style.padding = '6cqw';
      el.appendChild(inner);

      var line = document.createElement('div');
      line.style.fontSize = p.size + 'cqw';
      line.style.fontWeight = '800';
      line.style.lineHeight = '1.18';
      line.style.color = 'var(--md-sys-color-on-surface)';
      line.style.textAlign = p.align;
      line.style.maxWidth = '100%';
      inner.appendChild(line);

      var words = [];
      var raw = String(p.text || '').trim().split(/\s+/);
      raw.forEach(function (token) {
        /* *stars* mark a highlighted word; punctuation around the stars is kept. */
        var hl = token.indexOf('*') !== -1;
        var clean = token.replace(/\*/g, '');
        if (!clean) return;
        var span = document.createElement('span');
        span.style.display = 'inline-block';
        span.style.opacity = '0';
        if (hl) {
          span.style.color = 'var(--md-sys-color-primary)';
        }
        span.textContent = clean;
        line.appendChild(span);
        words.push(span);
        line.appendChild(document.createTextNode(' '));
      });

      function paint(t) {
        for (var i = 0; i < words.length; i++) {
          var k = u.ease.outCubic((t - i * p.stagger) / p.wordRise);
          words[i].style.opacity = String(u.clamp(k, 0, 1));
          words[i].style.transform = 'translateY(' + ((1 - k) * 0.6).toFixed(3) + 'em)';
        }
      }
      return { el: el, seek: paint };
    }
  });
})(window.CueLib);
