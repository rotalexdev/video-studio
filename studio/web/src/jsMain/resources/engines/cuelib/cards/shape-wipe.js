/**
 * transition/shape-wipe — Barrido de pantalla con FORMA, via SVG mask.
 *
 * The overlay is a full-bleed rect in the brand color, revealed by a mask
 * with two animated shapes (viewBox 100 x 177.78, preserveAspectRatio=none,
 * so coordinates are resolution independent):
 *
 *   - WHITE shape (IN):  the color GROWS as the shape sweeps the frame.
 *   - BLACK shape (OUT): the color is ERASED by the same shape sweeping on,
 *     revealing the stage center-out / top-down. Base mask = black.
 *
 * Shapes (all deterministic functions of the sweep progress p):
 *   circle  — expanding disc (r = p * 170, emphasized curves).
 *   diag    — slanted band edge (straight line with fixed skew S=30).
 *   curtain — liquid edge: yE(x) = Yedge + bulge*cos(pi*(x-50)/50) where the
 *             belly amplitude is a half-sine of p (born flat, dies flat), and
 *             the edge is sampled at 12 points -> Catmull-Rom open spline.
 *
 * A word (optional) lands on the color only while covered: spring + tracking
 * closing (the same "squeeze" craft as color-slam, one octave lower).
 *
 * M3 semantics: variant primary or inverse-surface. Zero hex.
 */
(function (C) {
  'use strict';
  var UID = 0;
  C.register({
    id: 'transition/shape-wipe',
    title: 'Shape Wipe',
    category: 'transition',
    layer: 'transition',
    intent: 'Wipe the whole frame with a shaped color reveal (circle, diagonal band or liquid curtain) carrying an optional word.',
    params: {
      shape: { type: 'string', default: 'curtain', enum: ['circle', 'diag', 'curtain'] },
      word: { type: 'string', default: '' },
      variant: { type: 'string', default: 'primary', enum: ['primary', 'dark'] },
      inDur: { type: 'number', default: 0.55, min: 0.15 },
      outDur: { type: 'number', default: 0.55, min: 0.15 }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease, S = C.Sketch;
      var el = document.createElement('div');
      u.fill(el);

      var svgNS = 'http://www.w3.org/2000/svg';
      var VH = 177.78;
      var maskId = 'cuelib-swipe-' + (++UID);

      var svg = document.createElementNS(svgNS, 'svg');
      svg.setAttribute('viewBox', '0 0 100 ' + VH);
      svg.setAttribute('preserveAspectRatio', 'none');
      svg.style.position = 'absolute';
      svg.style.inset = '0';
      svg.style.width = '100%';
      svg.style.height = '100%';
      el.appendChild(svg);

      var defs = document.createElementNS(svgNS, 'defs');
      var mask = document.createElementNS(svgNS, 'mask');
      mask.setAttribute('id', maskId);
      mask.setAttribute('maskUnits', 'userSpaceOnUse');
      mask.setAttribute('x', '0'); mask.setAttribute('y', '0');
      mask.setAttribute('width', '100'); mask.setAttribute('height', String(VH));

      var base = document.createElementNS(svgNS, 'rect');
      base.setAttribute('x', '0'); base.setAttribute('y', '0');
      base.setAttribute('width', '100'); base.setAttribute('height', String(VH));
      base.setAttribute('fill', 'black');
      mask.appendChild(base);

      var inShape;
      if (p.shape === 'circle') {
        inShape = document.createElementNS(svgNS, 'circle');
        inShape.setAttribute('cx', '50');
        inShape.setAttribute('cy', '44');
        inShape.setAttribute('fill', 'white');
      } else {
        inShape = document.createElementNS(svgNS, 'path');
        inShape.setAttribute('fill', 'white');
      }
      mask.appendChild(inShape);

      var outShape;
      if (p.shape === 'circle') {
        outShape = document.createElementNS(svgNS, 'circle');
        outShape.setAttribute('cx', '50');
        outShape.setAttribute('cy', '44');
        outShape.setAttribute('fill', 'black');
      } else {
        outShape = document.createElementNS(svgNS, 'path');
        outShape.setAttribute('fill', 'black');
      }
      mask.appendChild(outShape);
      defs.appendChild(mask);
      svg.appendChild(defs);

      var rect = document.createElementNS(svgNS, 'rect');
      rect.setAttribute('x', '0'); rect.setAttribute('y', '0');
      rect.setAttribute('width', '100'); rect.setAttribute('height', String(VH));
      rect.setAttribute('fill', p.variant === 'dark'
        ? 'var(--md-sys-color-inverse-surface)'
        : 'var(--md-sys-color-primary)');
      rect.setAttribute('mask', 'url(#' + maskId + ')');
      svg.appendChild(rect);

      /* Optional word on the color. */
      var word = null;
      if (p.word) {
        word = document.createElement('div');
        word.style.position = 'absolute';
        word.style.inset = '0';
        word.style.display = 'flex';
        word.style.alignItems = 'center';
        word.style.justifyContent = 'center';
        word.style.padding = '6cqw';
        var wIn = document.createElement('div');
        var len = Math.max(3, String(p.word).length);
        wIn.style.fontFamily = 'var(--cl-font-display)';
        wIn.style.fontSize = Math.min(18, 70 / (0.62 * len)).toFixed(2) + 'cqw';
        wIn.style.lineHeight = '1.08';
        wIn.style.textTransform = 'uppercase';
        wIn.style.textAlign = 'center';
        wIn.style.color = p.variant === 'dark'
          ? 'var(--md-sys-color-inverse-primary)'
          : 'var(--md-sys-color-on-primary)';
        wIn.textContent = String(p.word).toUpperCase();
        word.appendChild(wIn);
        el.appendChild(word);
      }

      var SKEW = 30;
      var tOutAt = Infinity;

      /* Curtain edge: y at x for progress q (0..1). Belly is a half sine of q. */
      function curtainPts(q, dir) {
        var yEdge = -24 + q * (VH + 48) * (dir === 'in' ? 1 : 1);
        var bulge = Math.sin(Math.PI * u.clamp(q, 0, 1)) * 22;
        var pts = [];
        for (var k = 0; k <= 12; k++) {
          var x = 100 * k / 12;
          var y = yEdge + bulge * Math.cos(Math.PI * (x - 50) / 50);
          pts.push([x, y]);
        }
        return pts;
      }
      function diagPts(q) {
        var x = -10 + q * (100 + SKEW + 20);
        return [[u.clamp(x, -40, 140), 0], [u.clamp(x - SKEW, -40, 140), VH]];
      }
      function pathAbove(pts2) { /* region ABOVE the sampled edge */
        var d = S.catmullOpen(pts2);
        return d + ' L 100 0 L 0 0 Z';
      }
      function bandLeft(l) { /* region LEFT of the diagonal edge */
        return 'M 0 0 L ' + l[0][0].toFixed(2) + ' 0 L ' + l[1][0].toFixed(2) + ' ' + VH + ' L 0 ' + VH + ' Z';
      }

      function paint(t) {
        var pin = E.emphasized(E.seg(t, 0, p.inDur));
        var qout = tOutAt === Infinity ? 0
          : E.emphasized(E.seg(t, tOutAt - p.outDur, p.outDur));

        if (p.shape === 'circle') {
          inShape.setAttribute('r', (pin * 170).toFixed(2));
          outShape.setAttribute('r', (qout * 170).toFixed(2));
        } else if (p.shape === 'diag') {
          inShape.setAttribute('d', bandLeft(diagPts(pin)));
          outShape.setAttribute('d', bandLeft(diagPts(qout)));
        } else {
          inShape.setAttribute('d', pathAbove(curtainPts(pin, 'in')));
          outShape.setAttribute('d', pathAbove(curtainPts(qout, 'out')));
        }

        if (word) {
          var hold = E.between(t, p.inDur * 0.75, (tOutAt === Infinity ? 9e9 : tOutAt - p.outDur * 0.35) + 0.12, 0.16);
          var s = Math.min(1.1, E.spring('snap', t - p.inDur * 0.55));
          var track = (1 - E.expoOut(E.seg(t, p.inDur * 0.55, 0.3))) * 0.12;
          word.style.opacity = hold.toFixed(3);
          word.firstChild.style.transform = 'scale(' + (0.9 + 0.1 * s).toFixed(4) + ')';
          word.firstChild.style.letterSpacing = (0.02 + track).toFixed(4) + 'em';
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
