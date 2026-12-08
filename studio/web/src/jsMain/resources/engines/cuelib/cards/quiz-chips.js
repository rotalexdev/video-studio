/**
 * narrative/quiz-chips — Pregunta + opciones, y la respuesta correcta se revela.
 *
 * Choreography:
 *   1. The question rises word by word (quadOut, 60ms stagger); *stars* mark
 *      a word in primary.
 *   2. Option chips pop in with backOut(1.4), each with a letter badge
 *      (A/B/C) in a secondary-container disc.
 *   3. At revealAt the correct chip crosses to primary (overlay fade 0.2s;
 *      text/badge swap AFTER the surface is solid, so the swap is invisible)
 *      and a check mark DRAWS via stroke-dashoffset (cubicOut, 0.22s). A ring
 *      pulse fires once around the chip.
 *   4. Wrong chips dim to 35% and shrink slightly (emphasized-accelerate) —
 *      they stay readable: the lesson is contrast, not erasure.
 *   5. Exit against the real tOut.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'narrative/quiz-chips',
    title: 'Quiz Chips',
    category: 'narrative',
    layer: 'content',
    intent: 'Ask a question with option chips, then reveal the right one with a drawn check and a ring pulse.',
    params: {
      question: { type: 'string', default: 'Que sostiene el habito?' },
      options: { type: 'string[]', default: ['Las ganas', 'El sistema', 'La suerte'] },
      correct: { type: 'number', default: 1, min: 0 },
      revealAt: { type: 'number', default: 2.0, min: 0.1 },
      stagger: { type: 'number', default: 0.35, min: 0.1 },
      qSize: { type: 'number', default: 5.4, min: 3 },
      oSize: { type: 'number', default: 4.4, min: 2.5 }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease, T = C.Text;
      var el = document.createElement('div');
      u.fill(el);
      el.style.display = 'flex';
      el.style.flexDirection = 'column';
      el.style.alignItems = 'center';
      el.style.justifyContent = 'center';
      el.style.gap = '3cqh';
      el.style.padding = '9cqw';
      el.style.opacity = '0';

      /* Question. */
      var q = document.createElement('div');
      q.style.fontFamily = 'var(--cl-font-body)';
      q.style.fontSize = p.qSize + 'cqw';
      q.style.fontWeight = '800';
      q.style.lineHeight = '1.35';
      q.style.textAlign = 'center';
      q.style.color = 'var(--md-sys-color-on-surface)';
      q.style.maxWidth = '86cqw';
      el.appendChild(q);
      var qWords = T.splitWords(q, String(p.question));

      /* Chips. */
      var list = document.createElement('div');
      list.style.display = 'flex';
      list.style.flexDirection = 'column';
      list.style.gap = '2.1cqh';
      list.style.width = '84cqw';
      el.appendChild(list);

      var LETTERS = ['A', 'B', 'C', 'D'];
      var chips = [];
      for (var i = 0; i < p.options.length && i < 4; i++) {
        (function (idx) {
          var chip = document.createElement('div');
          chip.style.position = 'relative';
          chip.style.display = 'flex';
          chip.style.alignItems = 'center';
          chip.style.gap = '3.4cqw';
          chip.style.background = 'var(--md-sys-color-surface-container-high)';
          chip.style.borderRadius = '3.6cqw';
          chip.style.padding = '2.5cqw 4.4cqw';
          chip.style.opacity = '0';

          var badge = document.createElement('div');
          badge.style.width = '6.4cqw'; badge.style.height = '6.4cqw';
          badge.style.borderRadius = '50%';
          badge.style.background = 'var(--md-sys-color-secondary-container)';
          badge.style.color = 'var(--md-sys-color-on-secondary-container)';
          badge.style.display = 'flex';
          badge.style.alignItems = 'center';
          badge.style.justifyContent = 'center';
          badge.style.fontFamily = 'var(--cl-font-body)';
          badge.style.fontSize = '3.2cqw';
          badge.style.fontWeight = '800';
          badge.style.flexShrink = '0';
          badge.textContent = LETTERS[idx];
          chip.appendChild(badge);

          var txt = document.createElement('div');
          txt.style.fontFamily = 'var(--cl-font-body)';
          txt.style.fontSize = p.oSize + 'cqw';
          txt.style.fontWeight = '600';
          txt.style.color = 'var(--md-sys-color-on-surface)';
          txt.style.flex = '1';
          txt.textContent = p.options[idx];
          chip.appendChild(txt);

          /* Correct-surface overlay + post-swap colored text layer. */
          var ov = document.createElement('div');
          u.fill(ov);
          ov.style.background = 'var(--md-sys-color-primary)';
          ov.style.borderRadius = 'inherit';
          ov.style.opacity = '0';
          chip.appendChild(ov);

          var txtOn = document.createElement('div');
          txtOn.style.position = 'absolute';
          txtOn.style.left = '4.4cqw';
          txtOn.style.right = '11cqw';
          txtOn.style.top = '50%';
          txtOn.style.transform = 'translateY(-50%)';
          txtOn.style.fontFamily = 'var(--cl-font-body)';
          txtOn.style.fontSize = p.oSize + 'cqw';
          txtOn.style.fontWeight = '600';
          txtOn.style.color = 'var(--md-sys-color-on-primary)';
          txtOn.style.opacity = '0';
          txtOn.textContent = p.options[idx];
          chip.appendChild(txtOn);

          /* Check mark draws after the surface turns. */
          var svgNS = 'http://www.w3.org/2000/svg';
          var svg = document.createElementNS(svgNS, 'svg');
          svg.setAttribute('viewBox', '0 0 10 8');
          svg.style.width = '4.6cqw';
          svg.style.height = '3.7cqw';
          svg.style.flexShrink = '0';
          svg.style.opacity = '0';
          var check = document.createElementNS(svgNS, 'path');
          check.setAttribute('d', 'M1 4.2 L3.8 6.8 L9 1.2');
          check.setAttribute('fill', 'none');
          check.setAttribute('stroke', 'var(--md-sys-color-on-primary)');
          check.setAttribute('stroke-width', '1.6');
          check.setAttribute('stroke-linecap', 'round');
          check.setAttribute('stroke-linejoin', 'round');
          check.setAttribute('pathLength', '1');
          check.style.strokeDasharray = '1';
          check.style.strokeDashoffset = '1';
          svg.appendChild(check);
          chip.appendChild(svg);

          /* One-shot ring pulse around the chip. */
          var ringP = document.createElement('div');
          ringP.style.position = 'absolute';
          ringP.style.inset = '-0.9cqw';
          ringP.style.borderRadius = '4.5cqw';
          ringP.style.border = '0.4cqw solid var(--md-sys-color-primary)';
          ringP.style.opacity = '0';
          chip.appendChild(ringP);

          list.appendChild(chip);
          chips.push({ box: chip, badge: badge, ov: ov, txt: txt, txtOn: txtOn, svg: svg, check: check, ring: ringP });
        })(i);
      }

      var tOutAt = Infinity;
      var isCorrect = p.correct >= 0 && p.correct < chips.length;

      function paint(t) {
        var inK = E.quadOut(E.seg(t, 0, 0.16));
        var okAll = tOutAt === Infinity ? 0 : E.seg(t, tOutAt - 0.3, 0.3);
        el.style.opacity = String(u.clamp(inK * (1 - okAll), 0, 1));
        el.style.transform = 'translateY(' + ((1 - inK) * 1.6 - okAll * 2).toFixed(3) + 'cqh)';

        for (var w = 0; w < qWords.length; w++) {
          var wk = E.quadOut(E.seg(t, 0.12 + w * 0.06, 0.26));
          qWords[w].el.style.opacity = String(u.clamp(wk * 1.3, 0, 1));
          qWords[w].el.style.transform = 'translateY(' + ((1 - wk) * 0.6).toFixed(3) + 'em)';
          qWords[w].el.style.color = qWords[w].hl ? 'var(--md-sys-color-primary)' : '';
        }

        for (var i = 0; i < chips.length; i++) {
          var ch = chips[i];
          var pop = E.backOut(E.seg(t, 0.3 + i * p.stagger, 0.34), 1.4);
          ch.box.style.opacity = String(u.clamp(pop * 1.4, 0, 1));
          ch.box.style.transform = 'translateY(' + ((1 - Math.min(pop, 1)) * 1.4).toFixed(3) + 'cqh) scale(' + (0.92 + 0.08 * Math.min(pop, 1)).toFixed(4) + ')';

          if (isCorrect && i === p.correct) {
            var rk = E.emphDecel(E.seg(t, p.revealAt, 0.2));
            ch.ov.style.opacity = rk.toFixed(3);
            var swap = rk >= 0.95; /* swap text color once the surface is solid */
            ch.txt.style.opacity = swap ? '0' : '1';
            ch.txtOn.style.opacity = swap ? '1' : '0';
            ch.badge.style.background = swap ? 'var(--md-sys-color-on-primary)' : '';
            ch.badge.style.color = swap ? 'var(--md-sys-color-primary)' : '';
            var ck = E.cubicOut(E.seg(t, p.revealAt + 0.18, 0.22));
            ch.svg.style.opacity = ck > 0 ? '1' : '0';
            ch.check.style.strokeDashoffset = (1 - ck).toFixed(4);
            var pu = E.pulse(t, p.revealAt + 0.1, 0.9);
            ch.ring.style.opacity = (0.7 * pu * (1 - pu) * 4).toFixed(3);
            ch.ring.style.transform = 'scale(' + (1 + pu * 0.04).toFixed(4) + ')';
          } else {
            var dim = E.emphAccel(E.seg(t, p.revealAt, 0.32));
            if (dim > 0 && isCorrect) {
              ch.box.style.opacity = String(u.clamp((1 - dim * 0.65) * Math.min(1, pop), 0, 1));
              ch.box.style.transform = 'scale(' + (1 - dim * 0.03).toFixed(4) + ')';
            }
          }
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
