/**
 * narrative/duel-split — Dos opciones frente a frente y un ganador.
 *
 * Choreography:
 *   1. A center divider draws downward (scaleY, expo.out, 0.25s).
 *   2. Both halves reveal FROM THE DIVIDER outward: clip-path insets start at
 *      50% (nothing) and close to 0 with emphasized-decelerate, while each
 *      half's content counter-translates (parallax into place).
 *   3. The VS chip pops with an underdamped spring + rotation settle; its
 *      overshoot is the "spin of the coin".
 *   4. At winAt the loser collapses (emphasized-accelerate: opacity, scale,
 *      push AWAY from the divider) and the winner crosses to
 *      primary-container with a snap spring (1.5% overshoot) plus a tertiary
 *      underline bar drawing under the label.
 *   5. Exit against the real tOut (setTimeWindow).
 *
 * M3 semantics: winner = primary-container (focus), underline = tertiary
 * (closes), loser dims — never red: a duel is contrast, not error.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'narrative/duel-split',
    title: 'Duel Split',
    category: 'narrative',
    layer: 'content',
    intent: 'Split the frame into two contenders with a VS beat, then collapse the loser and crown the winner.',
    params: {
      leftText: { type: 'string', default: 'MOTIVACIÓN' },
      rightText: { type: 'string', default: 'DISCIPLINA' },
      leftSub: { type: 'string', default: 'te enciende' },
      rightSub: { type: 'string', default: 'te mantiene' },
      winner: { type: 'string', default: 'right', enum: ['left', 'right'] },
      vsAt: { type: 'number', default: 0.55, min: 0 },
      winAt: { type: 'number', default: 2.0, min: 0.1 }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);
      el.style.opacity = '0';

      function half(side) { /* side: 'left' | 'right' */
        var h = document.createElement('div');
        h.style.position = 'absolute';
        h.style.top = '0'; h.style.bottom = '0';
        h.style.width = '50%';
        h.style[side] = '0';
        h.style.background = 'var(--md-sys-color-surface-container-high)';
        h.style.display = 'flex';
        h.style.flexDirection = 'column';
        h.style.alignItems = 'center';
        h.style.justifyContent = 'center';
        h.style.gap = '1.6cqh';
        h.style.overflow = 'hidden';
        var inner = document.createElement('div');
        inner.style.display = 'flex';
        inner.style.flexDirection = 'column';
        inner.style.alignItems = 'center';
        inner.style.gap = '1.4cqh';
        h.appendChild(inner);
        el.appendChild(h);
        return { box: h, inner: inner };
      }

      var L = half('left'), R = half('right');

      function title(text) {
        var t = document.createElement('div');
        var len = Math.max(4, String(text).length);
        t.style.fontFamily = 'var(--cl-font-display)';
        t.style.fontSize = Math.min(9.5, 44 / (0.62 * len)).toFixed(2) + 'cqw';
        t.style.lineHeight = '1.05';
        t.style.letterSpacing = '0.02em';
        t.style.color = 'var(--md-sys-color-on-surface)';
        t.style.textTransform = 'uppercase';
        t.style.textAlign = 'center';
        t.textContent = String(text).toUpperCase();
        return t;
      }
      function sub(text) {
        var s = document.createElement('div');
        s.style.fontFamily = 'var(--cl-font-body)';
        s.style.fontSize = '3.9cqw';
        s.style.fontWeight = '600';
        s.style.color = 'var(--md-sys-color-on-surface-variant)';
        s.textContent = text;
        return s;
      }
      L.title = title(p.leftText); L.sub = sub(p.leftSub);
      R.title = title(p.rightText); R.sub = sub(p.rightSub);
      L.inner.appendChild(L.title); L.inner.appendChild(L.sub);
      R.inner.appendChild(R.title); R.inner.appendChild(R.sub);

      /* Winner crossfade to primary-container + underline bar. */
      function winnerBits(h) {
        var ov = document.createElement('div');
        ov.style.position = 'absolute';
        ov.style.inset = '0';
        ov.style.background = 'var(--md-sys-color-primary-container)';
        ov.style.opacity = '0';
        /* UNDER the content: first child, or the crossfade hides the winner. */
        h.box.insertBefore(ov, h.box.firstChild);
        var barWrap = document.createElement('div');
        barWrap.style.position = 'relative';
        barWrap.style.width = '18cqw';
        barWrap.style.height = '0.8cqw';
        barWrap.style.overflow = 'hidden';
        barWrap.style.opacity = '0';
        var bar = document.createElement('div');
        u.fill(bar);
        bar.style.background = 'var(--md-sys-color-tertiary)';
        bar.style.borderRadius = '999px';
        bar.style.transform = 'scaleX(0)';
        bar.style.transformOrigin = p.winner === 'left' ? 'right' : 'left';
        barWrap.appendChild(bar);
        h.inner.appendChild(barWrap);
        h.overlay = ov; h.barWrap = barWrap; h.bar = bar;
      }
      winnerBits(L); winnerBits(R);
      var win = p.winner === 'left' ? L : R;
      var lose = p.winner === 'left' ? R : L;

      /* Divider draws first; halves reveal from it. */
      var divider = document.createElement('div');
      divider.style.position = 'absolute';
      divider.style.left = 'calc(50% - 0.25cqw)';
      divider.style.top = '0'; divider.style.bottom = '0';
      divider.style.width = '0.5cqw';
      divider.style.background = 'var(--md-sys-color-outline-variant)';
      divider.style.transformOrigin = 'top';
      divider.style.transform = 'scaleY(0)';
      el.appendChild(divider);

      /* VS chip. */
      var vs = document.createElement('div');
      vs.style.position = 'absolute';
      vs.style.left = '50%'; vs.style.top = '50%';
      vs.style.width = '17cqw'; vs.style.height = '17cqw';
      vs.style.marginLeft = '-8.5cqw'; vs.style.marginTop = '-8.5cqw';
      vs.style.borderRadius = '50%';
      vs.style.background = 'var(--md-sys-color-tertiary)';
      vs.style.display = 'flex';
      vs.style.alignItems = 'center';
      vs.style.justifyContent = 'center';
      vs.style.fontFamily = 'var(--cl-font-display)';
      vs.style.fontSize = '5.6cqw';
      vs.style.color = 'var(--md-sys-color-on-tertiary)';
      vs.style.opacity = '0';
      vs.textContent = 'VS';
      el.appendChild(vs);

      var tOutAt = Infinity;

      function paint(t) {
        var inK = E.quadOut(E.seg(t, 0, 0.15));
        var okAll = tOutAt === Infinity ? 0 : E.seg(t, tOutAt - 0.3, 0.3);
        el.style.opacity = String(u.clamp(inK * (1 - okAll), 0, 1));

        divider.style.transform = 'scaleY(' + E.expoOut(E.seg(t, 0.05, 0.28)).toFixed(4) + ')';

        /* Halves: clip reveals from the divider outward + parallax. */
        var hk = E.emphDecel(E.seg(t, 0.18, 0.45));
        L.box.style.clipPath = 'inset(0 0 0 ' + (50 * (1 - hk)).toFixed(3) + '%)';
        R.box.style.clipPath = 'inset(0 ' + (50 * (1 - hk)).toFixed(3) + '% 0 0)';
        L.inner.style.transform = 'translateX(' + (-6 * (1 - hk)).toFixed(3) + 'cqw)';
        R.inner.style.transform = 'translateX(' + (6 * (1 - hk)).toFixed(3) + 'cqw)';

        /* VS chip: spring pop + rotation settle. */
        var vsS = Math.min(1.12, E.spring('pop', t - p.vsAt));
        var vsK = E.quadOut(E.seg(t, p.vsAt, 0.12));
        var vsOut = E.emphAccel(E.seg(t, p.winAt, 0.28));
        vs.style.opacity = String(u.clamp(vsK * (1 - vsOut), 0, 1));
        vs.style.transform = 'scale(' + (0.55 + 0.45 * vsS).toFixed(4) + ') rotate(' + (-9 * (1 - vsS)).toFixed(2) + 'deg)';

        /* Win beat. */
        var wk = E.emphDecel(E.seg(t, p.winAt, 0.38));
        var wS = Math.min(1.08, E.spring('snap', t - p.winAt));
        var wGain = u.clamp((wS - 1) / 0.02, 0, 1); /* overshoot gain 0..1 */
        win.overlay.style.opacity = wk.toFixed(3);
        win.title.style.transform = 'scale(' + (1 + 0.055 * wGain).toFixed(4) + ')';
        win.title.style.color = 'var(--md-sys-color-on-primary-container)';
        win.sub.style.color = 'var(--md-sys-color-on-primary-container)';
        win.barWrap.style.opacity = wk.toFixed(3);
        win.bar.style.transform = 'scaleX(' + E.cubicOut(E.seg(t, p.winAt + 0.2, 0.3)).toFixed(4) + ')';

        var lk = E.emphAccel(E.seg(t, p.winAt, 0.4));
        var baseL = (1 - hk) * 6;
        lose.inner.style.opacity = String(u.clamp(1 - lk * 0.72, 0, 1));
        lose.inner.style.transform = 'translateX(' + (p.winner === 'left' ? baseL : -baseL).toFixed(3) + 'cqw) scale(' + (1 - lk * 0.04).toFixed(4) + ')';
        lose.box.style.filter = lk > 0 ? 'grayscale(' + (lk * 0.5).toFixed(3) + ')' : '';

        /* Exit: insets grow back to 50% — the frame closes toward the divider. */
        if (okAll > 0) {
          var eo = E.emphAccel(okAll);
          var inset = 50 * Math.max(1 - hk, eo);
          L.box.style.clipPath = 'inset(0 0 0 ' + inset.toFixed(3) + '%)';
          R.box.style.clipPath = 'inset(0 ' + inset.toFixed(3) + '% 0 0)';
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
