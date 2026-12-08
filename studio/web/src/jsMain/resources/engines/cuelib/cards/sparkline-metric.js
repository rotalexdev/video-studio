/**
 * data/sparkline-metric — La línea se dibuja sola y el número viaja en la punta.
 *
 * Math (the craft):
 *   - The curve is a MONOTONE CUBIC (Fritsch-Carlson) through the series:
 *     tangents are derived from secants, zeroed at sign changes, then clamped
 *     so a^2 + b^2 <= 9 — the interpolation never overshoots the data, so the
 *     line never "lies". Segments are emitted as exact Hermite -> cubic
 *     bezier (c1 = p0 + m0*dx/3, c2 = p1 - m1*dx/3): no sampling artifacts.
 *   - Draw-on uses pathLength="1" + stroke-dashoffset (1 -> 0, expo.out), so
 *     the stroke length is resolution independent.
 *   - The displayed value IS the curve tip: value(u) is the Hermite
 *     interpolation at the tip x, so the number and the line always agree.
 *     (An explicit `value` param overrides with a plain expo roll.)
 *   - Delta is computed at mount from the series; positive uses the
 *     tertiary-container pair, negative the error-container pair (M3
 *     semantics: tertiary closes the story, error warns).
 *   - After the draw, an expanding ring pulses at the tip (coseno envelope).
 *
 * Colors: primary line/dot, outline-variant grid, tertiary/error containers
 * for the delta chip. Zero hex.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'data/sparkline-metric',
    title: 'Sparkline Metric',
    category: 'data',
    layer: 'data',
    intent: 'A monotone-cubic line draws itself through the series while the number rides the tip; the delta chip closes the story.',
    params: {
      series: { type: 'string', default: '14,16,15,19,22,24' },
      value: { type: 'number', default: 0, min: 0 },
      suffix: { type: 'string', default: '%' },
      label: { type: 'string', default: 'constancia semanal' },
      deltaLabel: { type: 'string', default: 'vs inicio' },
      drawAt: { type: 'number', default: 0.4, min: 0 },
      drawDur: { type: 'number', default: 1.4, min: 0.3 },
      showArea: { type: 'boolean', default: true }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease;

      /* ---------- series + monotone tangents (Fritsch-Carlson) ---------- */
      var ys = String(p.series).split(',').map(function (s) { return parseFloat(s); })
        .filter(function (v) { return !isNaN(v); });
      if (ys.length < 2) ys = [0, 1];
      var n = ys.length;
      var xs = [];
      for (var i = 0; i < n; i++) xs.push(100 * i / (n - 1));
      var step = 100 / (n - 1);

      var yMin = Math.min.apply(null, ys), yMax = Math.max.apply(null, ys);
      if (yMax - yMin < 1e-9) yMax = yMin + 1;
      var pad = (yMax - yMin) * 0.18;
      yMin -= pad; yMax += pad;

      var d = [], mD = new Array(n);
      for (i = 0; i < n - 1; i++) d.push((ys[i + 1] - ys[i]) / step);
      mD[0] = d[0]; mD[n - 1] = d[n - 2];
      for (i = 1; i < n - 1; i++) {
        if (d[i - 1] * d[i] <= 0) { mD[i] = 0; continue; }
        mD[i] = (d[i - 1] + d[i]) / 2;
        var a = mD[i] / d[i - 1], b = mD[i] / d[i], s2 = a * a + b * b;
        if (s2 > 9) {
          var tt = 3 / Math.sqrt(s2);
          mD[i] = tt * (a * d[i - 1] + b * d[i]);
        }
      }

      /* data -> viewBox coords (100 x 56, y flipped, margins for grid) */
      function Y(v) { return 52 - (v - yMin) / (yMax - yMin) * 44; }
      var pts = [];
      for (i = 0; i < n; i++) pts.push([xs[i], Y(ys[i])]);
      var mS = []; /* screen tangents for the bezier emission */
      for (i = 0; i < n; i++) mS.push(-mD[i] * 44 / (yMax - yMin));

      var lineD = 'M ' + pts[0][0].toFixed(2) + ' ' + pts[0][1].toFixed(2);
      for (i = 0; i < n - 1; i++) {
        var dx = pts[i + 1][0] - pts[i][0];
        lineD += ' C ' + (pts[i][0] + dx / 3).toFixed(2) + ' ' + (pts[i][1] + mS[i] * dx / 3).toFixed(2) +
                 ' ' + (pts[i + 1][0] - dx / 3).toFixed(2) + ' ' + (pts[i + 1][1] - mS[i + 1] * dx / 3).toFixed(2) +
                 ' ' + pts[i + 1][0].toFixed(2) + ' ' + pts[i + 1][1].toFixed(2);
      }
      var areaD = lineD + ' L 100 56 L 0 56 Z';

      /* Hermite evaluation in DATA space: the number riding the tip. */
      function valueAt(ux) {
        var x = u.clamp(ux, 0, 1) * 100;
        var i2 = Math.min(Math.floor(x / step), n - 2);
        var t = (x - xs[i2]) / step;
        var h00 = 2 * t * t * t - 3 * t * t + 1;
        var h10 = t * t * t - 2 * t * t + t;
        var h01 = 3 * t * t - 2 * t * t * t;
        var h11 = t * t * t - t * t;
        return h00 * ys[i2] + h10 * step * mD[i2] + h01 * ys[i2 + 1] + h11 * step * mD[i2 + 1];
      }

      var hasDelta = ys[0] !== 0;
      var deltaPct = hasDelta ? (ys[n - 1] - ys[0]) / Math.abs(ys[0]) * 100 : null;

      /* ---------- DOM ---------- */
      var el = document.createElement('div');
      u.fill(el);
      el.style.display = 'flex';
      el.style.flexDirection = 'column';
      el.style.alignItems = 'center';
      el.style.justifyContent = 'center';
      el.style.gap = '2.4cqh';
      el.style.padding = '9cqw';
      el.style.opacity = '0';

      var valueRow = document.createElement('div');
      valueRow.style.display = 'flex';
      valueRow.style.alignItems = 'baseline';
      valueRow.style.gap = '1.4cqw';
      el.appendChild(valueRow);

      var val = document.createElement('div');
      val.style.fontFamily = 'var(--cl-font-display)';
      val.style.fontSize = '16cqw';
      val.style.lineHeight = '1';
      val.style.color = 'var(--md-sys-color-on-surface)';
      val.style.fontVariantNumeric = 'tabular-nums';
      valueRow.appendChild(val);

      var suf = document.createElement('div');
      suf.style.fontFamily = 'var(--cl-font-display)';
      suf.style.fontSize = '8cqw';
      suf.style.lineHeight = '1';
      suf.style.color = 'var(--md-sys-color-on-surface-variant)';
      suf.textContent = p.suffix;
      valueRow.appendChild(suf);

      var chip = document.createElement('div');
      chip.style.fontFamily = 'var(--cl-font-body)';
      chip.style.fontSize = '3.5cqw';
      chip.style.fontWeight = '700';
      chip.style.letterSpacing = '0.04em';
      chip.style.borderRadius = '999px';
      chip.style.padding = '0.9cqh 3.4cqw';
      chip.style.opacity = '0';
      if (hasDelta) {
        var pos = deltaPct >= 0;
        chip.style.background = pos ? 'var(--md-sys-color-tertiary-container)' : 'var(--md-sys-color-error-container)';
        chip.style.color = pos ? 'var(--md-sys-color-on-tertiary-container)' : 'var(--md-sys-color-on-error-container)';
        chip.textContent = (pos ? '+' : '') + Math.round(deltaPct) + '% ' + p.deltaLabel;
      } else {
        chip.style.display = 'none';
      }
      el.appendChild(chip);

      var svgNS = 'http://www.w3.org/2000/svg';
      var svg = document.createElementNS(svgNS, 'svg');
      svg.setAttribute('viewBox', '0 0 100 56');
      svg.setAttribute('preserveAspectRatio', 'none');
      svg.style.width = '84cqw';
      svg.style.height = '47cqw';
      svg.style.overflow = 'visible';

      for (i = 0; i < 3; i++) {
        var grid = document.createElementNS(svgNS, 'line');
        grid.setAttribute('x1', '0'); grid.setAttribute('x2', '100');
        grid.setAttribute('y1', String(14 + i * 16)); grid.setAttribute('y2', String(14 + i * 16));
        grid.setAttribute('stroke', 'var(--md-sys-color-outline-variant)');
        grid.setAttribute('stroke-width', '0.4');
        grid.setAttribute('opacity', '0.55');
        grid.setAttribute('vector-effect', 'non-scaling-stroke');
        svg.appendChild(grid);
      }

      if (p.showArea) {
        var area = document.createElementNS(svgNS, 'path');
        area.setAttribute('d', areaD);
        area.setAttribute('fill', 'color-mix(in oklab, var(--md-sys-color-primary) 16%, transparent)');
        svg.appendChild(area);
      }

      var lineP = document.createElementNS(svgNS, 'path');
      lineP.setAttribute('d', lineD);
      lineP.setAttribute('fill', 'none');
      lineP.setAttribute('stroke', 'var(--md-sys-color-primary)');
      lineP.setAttribute('stroke-width', '2');
      lineP.setAttribute('stroke-linecap', 'round');
      lineP.setAttribute('vector-effect', 'non-scaling-stroke');
      lineP.setAttribute('pathLength', '1');
      lineP.style.strokeDasharray = '1';
      lineP.style.strokeDashoffset = '1';
      svg.appendChild(lineP);

      var dotEls = [];
      for (i = 0; i < n; i++) {
        var dot = document.createElementNS(svgNS, 'circle');
        dot.setAttribute('cx', pts[i][0].toFixed(2));
        dot.setAttribute('cy', pts[i][1].toFixed(2));
        dot.setAttribute('r', '1.15');
        dot.setAttribute('fill', 'var(--md-sys-color-primary)');
        dot.style.opacity = '0';
        svg.appendChild(dot);
        dotEls.push(dot);
      }

      var ring = document.createElementNS(svgNS, 'circle');
      ring.setAttribute('cx', '100');
      ring.setAttribute('cy', pts[n - 1][1].toFixed(2));
      ring.setAttribute('fill', 'none');
      ring.setAttribute('stroke', 'var(--md-sys-color-primary)');
      ring.setAttribute('stroke-width', '0.7');
      ring.setAttribute('vector-effect', 'non-scaling-stroke');
      ring.style.opacity = '0';
      svg.appendChild(ring);

      var tip = document.createElementNS(svgNS, 'circle');
      tip.setAttribute('r', '1.7');
      tip.setAttribute('fill', 'var(--md-sys-color-primary)');
      tip.style.opacity = '0';
      svg.appendChild(tip);

      el.appendChild(svg);

      var label = document.createElement('div');
      label.style.fontFamily = 'var(--cl-font-body)';
      label.style.fontSize = '4cqw';
      label.style.fontWeight = '600';
      label.style.color = 'var(--md-sys-color-on-surface-variant)';
      label.textContent = p.label;
      el.appendChild(label);

      var tOutAt = Infinity;

      function paint(t) {
        var inK = E.emphDecel(E.seg(t, 0, 0.3));
        var ok = tOutAt === Infinity ? 0 : E.seg(t, tOutAt - 0.32, 0.32);
        el.style.opacity = String(u.clamp(inK * (1 - ok), 0, 1));
        el.style.transform = 'translateY(' + ((1 - inK) * 2.4 - ok * 2.5).toFixed(3) + 'cqh)';

        /* Draw: expo.out dashoffset; tip rides the curve. */
        var pk = E.expoOut(E.seg(t, p.drawAt, p.drawDur));
        lineP.style.strokeDashoffset = (1 - pk).toFixed(4);
        if (p.showArea) area.style.clipPath = 'inset(0 ' + ((1 - pk) * 100).toFixed(2) + '% 0 0)';

        var tipY = Y(valueAt(pk));
        tip.setAttribute('cx', (pk * 100).toFixed(2));
        tip.setAttribute('cy', tipY.toFixed(2));
        tip.style.opacity = pk > 0.001 ? '1' : '0';

        for (var i2 = 0; i2 < n; i2++) {
          var dk = E.backOut(E.seg(t, p.drawAt + p.drawDur * (xs[i2] / 100), 0.2), 1.7);
          dotEls[i2].style.opacity = String(u.clamp(dk * 1.4, 0, 1));
          dotEls[i2].style.transform = 'scale(' + dk.toFixed(3) + ')';
        }

        /* Value: rides the tip, or rolls to the explicit value. */
        var shown = p.value > 0
          ? p.value * E.expoOut(E.seg(t, p.drawAt, p.drawDur))
          : valueAt(pk);
        val.textContent = u.fmt(Math.round(shown * 10) / 10, Math.abs(shown % 1) > 0.04 ? 1 : 0);

        /* Ring pulse at the tip after the draw settles. */
        var pu = E.pulse(t, p.drawAt + p.drawDur + 0.1, 1.8);
        ring.setAttribute('r', (2.2 + 5 * pu).toFixed(2));
        ring.setAttribute('cx', (pk * 100).toFixed(2));
        ring.setAttribute('cy', tipY.toFixed(2));
        ring.style.opacity = (pk >= 1 ? 0.55 * (1 - pu) : 0).toFixed(3);

        /* Chip: closes the story once the line is drawn. */
        var ck = E.emphDecel(E.seg(t, p.drawAt + p.drawDur + 0.15, 0.35));
        chip.style.opacity = ck.toFixed(3);
        chip.style.transform = 'translateY(' + ((1 - ck) * 1.2).toFixed(3) + 'cqh)';
      }
      return {
        el: el,
        seek: paint,
        setTimeWindow: function (tIn, tOut) { tOutAt = tOut; }
      };
    }
  });
})(window.CueLib);
