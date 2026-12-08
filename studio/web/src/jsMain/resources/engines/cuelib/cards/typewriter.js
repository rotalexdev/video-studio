/**
 * text/typewriter — Punchline que se escribe sola, carácter a carácter.
 *
 * Choreography:
 *   1. The line fades in (0.18s quadOut) empty, with the caret waiting at the
 *      start in primary.
 *   2. Characters type on with a DETERMINISTIC HUMAN RHYTHM: base 1/cps plus
 *      fixed pauses after punctuation (. ! ? -> +0.30s, ; : , -> +0.18s).
 *      Same text -> same schedule -> same frame, forever.
 *   3. Each character settles with a CRITICALLY damped spring (glide, no
 *      overshoot): typing feels mechanical, not bouncy, and a small scale
 *      landing (1.18 -> 1) gives each key a physical "press".
 *   4. The caret tracks the typed head inside the current word wrapper; while
 *      typing it stays solid, after the last char it blinks at a 50% duty
 *      cycle (1.3 Hz) so the hold never looks frozen.
 *   5. Exit: rise + fade against the real tOut (setTimeWindow).
 *
 * Colors: on-surface text, primary caret. Highlight stars (*) are accepted by
 * the splitter and render in primary for one-word accents.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'text/typewriter',
    title: 'Typewriter',
    category: 'text',
    layer: 'text',
    intent: 'Type a punchline live, char by char, with human punctuation pauses and a caret that keeps blinking on hold.',
    params: {
      text: { type: 'string', default: 'no necesitas más ganas. necesitás menos fricción.' },
      cps: { type: 'number', default: 13, min: 4 },
      startAt: { type: 'number', default: 0.35, min: 0 },
      caret: { type: 'boolean', default: true },
      size: { type: 'number', default: 6.2, min: 2.5 },
      align: { type: 'string', default: 'center', enum: ['center', 'left'] }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease, T = C.Text;
      var el = document.createElement('div');
      u.fill(el);
      el.style.display = 'flex';
      el.style.alignItems = 'center';
      el.style.justifyContent = p.align === 'left' ? 'flex-start' : 'center';
      el.style.padding = '10cqw';
      el.style.opacity = '0';

      var line = document.createElement('div');
      line.style.fontFamily = 'var(--cl-font-body)';
      line.style.fontSize = p.size + 'cqw';
      line.style.fontWeight = '600';
      line.style.lineHeight = '1.5';
      line.style.letterSpacing = '0.005em';
      line.style.color = 'var(--md-sys-color-on-surface)';
      line.style.textAlign = p.align;
      line.style.maxWidth = '84cqw';
      el.appendChild(line);

      var chars = T.splitChars(line, String(p.text));

      /* Deterministic schedule: 1/cps per char + fixed punctuation pauses. */
      var PAUSE = { '.': 0.30, '!': 0.30, '?': 0.30, ';': 0.18, ':': 0.18, ',': 0.16 };
      var base = 1 / Math.max(4, p.cps);
      var tStart = new Array(chars.length);
      var acc = p.startAt;
      for (var i = 0; i < chars.length; i++) {
        tStart[i] = acc;
        acc += base + (PAUSE[chars[i].text] || 0);
      }
      var tDone = acc;

      /* Caret: primary block that lives INSIDE the current word wrapper. */
      var caret = document.createElement('span');
      caret.style.display = 'inline-block';
      caret.style.width = '0.085em';
      caret.style.height = '1.04em';
      caret.style.marginLeft = '0.06em';
      caret.style.verticalAlign = '-0.14em';
      caret.style.background = 'var(--md-sys-color-primary)';
      caret.style.borderRadius = '0.02em';
      if (p.caret) line.appendChild(caret);

      /* Critically damped press for each char (no overshoot: typing). */
      var glide = E.springFn(1.0, 5.0);

      var tOutAt = Infinity;
      var caretAt = -1;

      function placeCaret(n) {
        if (!p.caret || n === caretAt) return;
        caretAt = n;
        if (n === 0) {
          line.insertBefore(caret, line.firstChild);
        } else {
          var prev = chars[n - 1].el;
          prev.parentNode.insertBefore(caret, prev.nextSibling);
        }
      }

      function paint(t) {
        var inK = E.quadOut(E.seg(t, 0, 0.18));
        var ok = tOutAt === Infinity ? 0 : E.seg(t, tOutAt - 0.3, 0.3);
        el.style.opacity = String(u.clamp(inK * (1 - ok), 0, 1));
        el.style.transform = 'translateY(' + (-ok * 2.2).toFixed(3) + 'cqh)';

        var typed = 0;
        for (var i = 0; i < chars.length; i++) {
          var dt = t - tStart[i];
          if (dt <= 0) {
            chars[i].el.style.opacity = '0';
            chars[i].el.style.transform = 'scale(1.18)';
            continue;
          }
          typed = i + 1;
          var g = glide(Math.min(dt, 0.3));
          var hl = chars[i].hl;
          chars[i].el.style.opacity = String(u.clamp(dt / 0.05, 0, 1));
          chars[i].el.style.transform = 'scale(' + (1.18 - 0.18 * g).toFixed(4) + ')';
          chars[i].el.style.color = hl ? 'var(--md-sys-color-primary)' : '';
        }
        placeCaret(typed);

        if (p.caret) {
          /* Solid while typing; 50% duty blink after the last char. */
          var solid = t < tDone;
          caret.style.opacity = solid
            ? '1'
            : (Math.sin(2 * Math.PI * 1.3 * (t - tDone)) > 0 ? '1' : '0');
        }
      }
      return {
        el: el,
        seek: paint,
        setTimeWindow: function (tIn, tOut) { tOutAt = tOut; }
      };
    }
  });
})(window.CueLib);
