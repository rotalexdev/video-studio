/**
 * emphasis/hand-circle — Círculo dibujado "a mano" alrededor de un dato.
 *
 * Qué hace: la frase entra palabra a palabra; al llegar `drawAt` se dibuja
 * alrededor de la palabra objetivo (subcadena marcada con *asteriscos*) una
 * elipse imperfecta en dos pasadas de trazo (CueLib.Sketch, seed fija), con
 * stroke-dashoffset dibujándose en 0.55s con curva power2.inOut — el gesto
 * de un marcador real. Después del dibujo entra un glow que respira con
 * seno (período 1.6s, amplitud contenida) para sostener la mirada SIN
 * parpadear ni gritar.
 *
 * La card es de énfasis: el texto es suyo (para composiciones grandes usá
 * la card sobre b-roll con target vacío -> solo dibuja el óvalo en x/y/r).
 * Colores: primary para el trazo, glow vía color-mix de primary.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'emphasis/hand-circle',
    title: 'Hand Circle',
    category: 'emphasis',
    layer: 'emphasis',
    intent: 'Draw a hand-marker ellipse around the key word or figure while the VO says it, with a soft breathing glow.',
    params: {
      text: { type: 'string', default: 'el *73%* abandona en la semana 2' },
      size: { type: 'number', default: 7, min: 3 },
      drawAt: { type: 'number', default: 0.8, min: 0 },
      drawDur: { type: 'number', default: 0.55, min: 0.15 },
      strokeW: { type: 'number', default: 3.2, min: 1.5, max: 8 },
      glow: { type: 'boolean', default: true },
      align: { type: 'string', default: 'center', enum: ['center', 'left'] }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease, T = C.Text, S = C.Sketch;
      var el = document.createElement('div');
      u.fill(el);

      var inner = document.createElement('div');
      inner.style.position = 'absolute';
      inner.style.inset = '0';
      inner.style.display = 'flex';
      inner.style.alignItems = 'center';
      inner.style.justifyContent = 'center';
      inner.style.padding = '7cqw';
      el.appendChild(inner);

      var line = document.createElement('div');
      line.style.fontSize = p.size + 'cqw';
      line.style.fontWeight = '700';
      line.style.lineHeight = '1.45';
      line.style.color = 'var(--md-sys-color-on-surface)';
      line.style.textAlign = p.align;
      line.style.maxWidth = '88cqw';
      inner.appendChild(line);

      var words = T.splitWords(line, p.text);
      var startIdx = -1, endIdx = -1; /* palabras contiguas marcadas */
      for (var i = 0; i < words.length; i++) {
        if (words[i].hl) {
          if (startIdx < 0) startIdx = i;
          endIdx = i;
        }
      }

      /* SVG overlay a pantalla completa; el path se calcula contra la caja
         real de las palabras objetivo (medição estable por seek). */
      var NS = 'http://www.w3.org/2000/svg';
      var svg = document.createElementNS(NS, 'svg');
      u.fill(svg);
      svg.style.overflow = 'visible';
      el.appendChild(svg);
      var paths = [];
      var gen = null, pass2 = null, measured = false, lastW = -1;
      var tOutAt = Infinity;

      function build(r, cr) {
        while (svg.firstChild) svg.removeChild(svg.firstChild);
        paths = [];
        var pad = p.strokeW * 1.7 + 9;
        var cx = r.left - cr.left + r.width / 2;
        var cy = r.top - cr.top + r.height / 2;
        var rx = r.width / 2 + pad;
        var ry = r.height / 2 + pad * 0.66;
        var passes = S.ellipsePath({ cx: cx, cy: cy, rx: rx, ry: ry, seed: 21, passes: 2, wobble: 0.045 });
        for (var k = 0; k < passes.length; k++) {
          var path = document.createElementNS(NS, 'path');
          path.setAttribute('d', passes[k].d);
          path.setAttribute('fill', 'none');
          path.setAttribute('stroke', 'var(--md-sys-color-primary)');
          path.setAttribute('stroke-width', String(k === 0 ? p.strokeW : p.strokeW * 0.72));
          path.setAttribute('stroke-linecap', 'round');
          path.setAttribute('opacity', k === 0 ? '0.95' : '0.55');
          path.style.transform = 'rotate(' + passes[k].rot + 'deg)';
          path.style.transformOrigin = cx + 'px ' + cy + 'px';
          path.style.filter = p.glow
            ? 'drop-shadow(0 0 6px color-mix(in oklab, var(--md-sys-color-primary) 55%, transparent))'
            : '';
          svg.appendChild(path);
          paths.push(path);
        }
      }

      function measure() {
        if (startIdx < 0) return;
        /* Unión de las cajas de LAYOUT (offset*) de la primera a la última
           palabra marcada: offset* ignora transforms, así la elipse no persigue
           la entrada animada de las palabras. */
        var a = words[startIdx].el;
        var b = words[endIdx].el;
        var left = Math.min(a.offsetLeft, b.offsetLeft);
        var top = Math.min(a.offsetTop, b.offsetTop);
        var right = Math.max(a.offsetLeft + a.offsetWidth, b.offsetLeft + b.offsetWidth);
        var bottom = Math.max(a.offsetTop + a.offsetHeight, b.offsetTop + b.offsetHeight);
        if (right - left <= 0) return;
        if (measured && Math.abs(right - left - lastW) < 1) return;
        lastW = right - left;
        build({ left: left, top: top, width: right - left, height: bottom - top }, { left: 0, top: 0 });
        measured = true;
      }

      function paint(t) {
        measure();

        /* Entrada de la frase (rápida, deja leer temprano). */
        for (var i = 0; i < words.length; i++) {
          var k = E.quadOut(E.seg(t, 0.05 + i * 0.045, 0.35));
          words[i].el.style.opacity = String(u.clamp(k, 0, 1));
          words[i].el.style.transform = 'translateY(' + ((1 - k) * 0.35).toFixed(3) + 'em)';
        }

        /* Dibujo del trazo: pasadas 1 y 2 con leve retraso entre sí. */
        for (var j = 0; j < paths.length; j++) {
          var L = paths[j].getTotalLength ? paths[j].getTotalLength() : 0;
          if (!L) continue;
          var dk = j === 0
            ? E.cubicInOut(E.seg(t, p.drawAt, p.drawDur))
            : E.cubicInOut(E.seg(t, p.drawAt + p.drawDur * 0.22, p.drawDur * 0.9));
          paths[j].style.strokeDasharray = String(L);
          paths[j].style.strokeDashoffset = String(L * (1 - dk));
        }

        /* Glow respirado SOLO después del dibujo (seno, período 1.6s). */
        if (p.glow && paths.length) {
          var done = p.drawAt + p.drawDur;
          var br = t >= done ? 0.72 + 0.28 * E.pulse(t - done, 0, 1.6) : (t >= p.drawAt ? 0.72 : 0);
          paths[0].style.opacity = String(br);
        }

        /* Salida limpia contra el tOut real. */
        if (tOutAt !== Infinity) {
          var ok = E.emphAccel(E.seg(t, tOutAt - 0.3, 0.3));
          if (ok > 0) {
            inner.style.opacity = String(1 - ok);
            svg.style.opacity = String(1 - ok);
          } else {
            inner.style.opacity = '1';
            svg.style.opacity = '1';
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
