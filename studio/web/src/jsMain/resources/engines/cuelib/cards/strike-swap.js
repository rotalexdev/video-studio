/**
 * emphasis/strike-swap — Tachar la palabra equivocada, revelar la correcta.
 *
 * Coreografía del "mito -> realidad":
 *   1. La palabra A (Anton, mayúsculas, on-surface) está en escena.
 *   2. En `strikeAt` una línea roja (token error — semántica M3 de negación)
 *      se dibuja DE IZQUIERDA A DERECHA atravesando la palabra (Sketch,
 *      leve arco de marcador real, cubicOut 0.3s).
 *   3. En `swapAt`: la palabra A cae y se apaga (emphasized-accelerate) y la
 *      palabra B sube al mismo slot con resorte `snap` y color primary.
 *   4. Opcional: una nota corta (Inter, on-surface-variant) aparece debajo
 *      en `noteAt` para rematar la idea.
 *
 * Slot único: A y B comparten la misma celda de grid, así el swap es un
 * relevo limpio sin saltos de layout.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'emphasis/strike-swap',
    title: 'Strike Swap',
    category: 'emphasis',
    layer: 'emphasis',
    intent: 'Strike through the wrong word and swap in the right one, myth-buster style, synced to the VO.',
    params: {
      from: { type: 'string', default: 'MOTIVACIÓN' },
      to: { type: 'string', default: 'DISCIPLINA' },
      note: { type: 'string', default: 'no confíes en la chispa. construís el motor.' },
      size: { type: 'number', default: 11, min: 4 },
      strikeAt: { type: 'number', default: 0.9, min: 0 },
      swapAt: { type: 'number', default: 1.5, min: 0.1 },
      noteAt: { type: 'number', default: 2.1, min: 0 }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease, S = C.Sketch;
      var el = document.createElement('div');
      u.fill(el);

      var inner = document.createElement('div');
      inner.style.position = 'absolute';
      inner.style.inset = '0';
      inner.style.display = 'flex';
      inner.style.flexDirection = 'column';
      inner.style.alignItems = 'center';
      inner.style.justifyContent = 'center';
      inner.style.gap = '3cqh';
      inner.style.padding = '8cqw';
      el.appendChild(inner);

      /* Slot único con las dos palabras superpuestas. */
      var slot = document.createElement('div');
      slot.style.position = 'relative';
      slot.style.display = 'grid';
      slot.style.placeItems = 'center';
      slot.style.minWidth = '70cqw';
      slot.appendChild(document.createElement('div'));
      var wordA = document.createElement('div');
      wordA.style.gridArea = '1 / 1';
      var wordB = document.createElement('div');
      wordB.style.gridArea = '1 / 1';
      [wordA, wordB].forEach(function (w) {
        w.style.fontFamily = 'var(--cl-font-display)';
        var len = Math.max(4, Math.max(p.from.length, p.to.length));
        w.style.fontSize = Math.min(13, 78 / (0.6 * len)).toFixed(2) + 'cqw';
        w.style.lineHeight = '1.1';
        w.style.letterSpacing = '0.02em';
        w.style.textTransform = 'uppercase';
        w.style.textAlign = 'center';
        slot.appendChild(w);
      });
      wordA.textContent = p.from;
      wordA.style.color = 'var(--md-sys-color-on-surface)';
      wordB.textContent = p.to;
      wordB.style.color = 'var(--md-sys-color-primary)';
      wordB.style.transform = 'translateY(1.6em)';
      wordB.style.opacity = '0';
      inner.appendChild(slot);

      /* Tachado en SVG sobre la palabra A (medição estable). */
      var NS = 'http://www.w3.org/2000/svg';
      var svg = document.createElementNS(NS, 'svg');
      u.fill(svg);
      svg.style.overflow = 'visible';
      el.appendChild(svg);
      var strike = document.createElementNS(NS, 'path');
      strike.setAttribute('fill', 'none');
      strike.setAttribute('stroke', 'var(--md-sys-color-error)');
      strike.setAttribute('stroke-width', String(Math.max(2.4, p.size * 0.22)));
      strike.setAttribute('stroke-linecap', 'round');
      strike.style.filter = 'drop-shadow(0 0 5px color-mix(in oklab, var(--md-sys-color-error) 45%, transparent))';
      svg.appendChild(strike);
      var measured = false, lastW = -1;

      /** Suma la cadena de offsets hasta la card (los offset* son relativos al
          offsetParent inmediato; el tachado vive en coords de la card). */
      function offsetWithin(node, ancestor) {
        var x = 0, y = 0;
        while (node && node !== ancestor) {
          x += node.offsetLeft;
          y += node.offsetTop;
          node = node.offsetParent;
        }
        return { x: x, y: y };
      }

      function measure() {
        /* Layout puro (offset*): el rect visual incluiría la caída de la
           palabra A tras el swap y el tachado seguiría el transform. */
        var lw = wordA.offsetWidth;
        if (!lw) return;
        if (measured && Math.abs(lw - lastW) < 1) return;
        lastW = lw;
        var o = offsetWithin(wordA, el);
        var passes = S.linePath({
          x1: o.x - lw * 0.07,
          y1: o.y + wordA.offsetHeight * 0.52,
          x2: o.x + lw + lw * 0.07,
          y2: o.y + wordA.offsetHeight * 0.42,
          seed: 33, passes: 1, wobble: 0.035
        });
        strike.setAttribute('d', passes[0].d);
        measured = true;
      }

      /* Nota debajo. */
      var note = document.createElement('div');
      note.style.fontFamily = 'var(--cl-font-body)';
      note.style.fontSize = '4.4cqw';
      note.style.fontWeight = '600';
      note.style.color = 'var(--md-sys-color-on-surface-variant)';
      note.style.textAlign = 'center';
      note.style.opacity = '0';
      note.textContent = p.note;
      inner.appendChild(note);

      var tOutAt = Infinity;

      function paint(t) {
        measure();
        var L = strike.getTotalLength ? strike.getTotalLength() : 0;
        if (L) {
          var dk = E.cubicOut(E.seg(t, p.strikeAt, 0.3));
          strike.style.strokeDasharray = String(L);
          strike.style.strokeDashoffset = String(L * (1 - dk));
          strike.style.opacity = t >= p.strikeAt ? '0.95' : '0';
        }

        /* Relevo en el slot: A cae, B sube con snap. */
        var fall = E.emphAccel(E.seg(t, p.swapAt, 0.3));
        wordA.style.opacity = String(u.clamp(1 - fall, 0, 1));
        wordA.style.transform = 'translateY(' + (fall * 0.55).toFixed(3) + 'em)';

        var rise = E.spring('snap', t - p.swapAt);
        wordB.style.opacity = String(u.clamp(E.quadOut(E.seg(t, p.swapAt, 0.22)), 0, 1));
        wordB.style.transform = 'translateY(' + ((1 - Math.min(1.08, rise)) * 1.6).toFixed(3) + 'em)';

        /* El tachado cae con la palabra A. */
        if (L) strike.style.opacity = String(u.clamp((t >= p.strikeAt ? 0.95 : 0) * (1 - fall), 0, 1));

        var nk = E.emphDecel(E.seg(t, p.noteAt, 0.4));
        note.style.opacity = nk.toFixed(3);
        note.style.transform = 'translateY(' + ((1 - nk) * 0.8).toFixed(3) + 'em)';

        if (tOutAt !== Infinity) {
          var ok = E.seg(t, tOutAt - 0.3, 0.3);
          if (ok > 0) {
            el.style.opacity = String(1 - E.emphAccel(ok));
          }
        } else {
          el.style.opacity = '1';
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
