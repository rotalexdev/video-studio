/**
 * text/quote-card — A quote card rises into center stage with M3
 * emphasized-decelerate, with an optional author line. Container colors come
 * only from M3 tokens.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'text/quote-card',
    title: 'Quote Card',
    category: 'text',
    layer: 'text',
    intent: 'Show a short quote as a card while the VO reads it.',
    params: {
      quote: { type: 'string', default: 'La disciplina es elegir entre lo que quieres ahora y lo que quieres más.' },
      author: { type: 'string', default: '' },
      size: { type: 'number', default: 5.2, min: 2 },
      rise: { type: 'number', default: 0.5, min: 0.1 }
    },
    mount: function (stage, p) {
      var u = C.util;
      var E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);

      var wrap = document.createElement('div');
      wrap.style.position = 'absolute';
      wrap.style.left = '7cqw';
      wrap.style.right = '7cqw';
      wrap.style.top = '50%';
      wrap.style.transform = 'translateY(-50%)';

      var card = document.createElement('div');
      card.style.background = 'var(--md-sys-color-surface-container)';
      card.style.border = '1px solid var(--md-sys-color-outline-variant)';
      card.style.borderRadius = '4cqw';
      card.style.padding = '6cqw';
      card.style.fontSize = p.size + 'cqw';
      card.style.opacity = '0';

      var q = document.createElement('div');
      q.style.color = 'var(--md-sys-color-on-surface)';
      q.style.fontWeight = '600';
      q.style.lineHeight = '1.35';
      q.textContent = p.quote;
      card.appendChild(q);

      var author = null;
      if (p.author) {
        author = document.createElement('div');
        author.style.marginTop = '3cqh';
        author.style.fontSize = '0.55em';
        author.style.fontWeight = '700';
        author.style.color = 'var(--md-sys-color-primary)';
        author.style.opacity = '0';
        author.textContent = '\u2014 ' + p.author;
        card.appendChild(author);
      }

      wrap.appendChild(card);
      el.appendChild(wrap);

      function paint(t) {
        var k = E.emphDecel(u.clamp(t / p.rise, 0, 1));
        card.style.opacity = String(u.clamp(k, 0, 1));
        card.style.transform = 'translateY(' + ((1 - k) * 0.8).toFixed(3) + 'em)';
        if (author) author.style.opacity = String(u.smooth(t, p.rise, p.rise + 0.3));
      }
      return { el: el, seek: paint };
    }
  });
})(window.CueLib);
