/**
 * text/keyword-pop — Caption legible donde UNA palabra estalla.
 *
 * Diseño: la frase entra palabra a palabra (rápido, 60ms de stagger) para
 * quedar legible temprano. Al llegar `popAt` (el momento del VO):
 *   - la palabra clave (*) escala con resorte `pop` (8.4% de overshoot) y
 *     pasa a primary;
 *   - se dibuja un subrayado-slab bajo la palabra (scaleX expo.out, con un
 *     desplazamiento de -8% para que sobresalga a la izquierda, como un
 *     marcador real);
 *   - el RESTO de la frase se atenúa a `dimRest` con emphasized-accelerate,
 *     para que la mirada se resuelva sola hacia la palabra destacada.
 * La restauración y la salida son absolutas (seek): restaurar es solo
 * volver a escribir el estado de t, sin estados acumulados.
 *
 * Colores: on-surface para la frase, primary + color-mix para el foco.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'text/keyword-pop',
    title: 'Keyword Pop',
    category: 'text',
    layer: 'text',
    intent: 'Keep a readable caption and make ONE keyword spring out with a marker underline right when the VO says it.',
    params: {
      text: { type: 'string', default: 'La motivación te enciende. El *sistema* te mantiene.' },
      size: { type: 'number', default: 6.2, min: 3 },
      inAt: { type: 'number', default: 0.1, min: 0 },
      wordStagger: { type: 'number', default: 0.06, min: 0.01 },
      popAt: { type: 'number', default: 1.2, min: 0 },
      popDur: { type: 'number', default: 0.55, min: 0.15 },
      dimRest: { type: 'number', default: 0.5, min: 0.15, max: 1 },
      align: { type: 'string', default: 'center', enum: ['center', 'left'] }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease, T = C.Text;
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
      line.style.lineHeight = '1.4';
      line.style.color = 'var(--md-sys-color-on-surface)';
      line.style.textAlign = p.align;
      line.style.maxWidth = '86cqw';
      inner.appendChild(line);

      var words = T.splitWords(line, p.text);
      var keyIdx = -1;
      for (var i = 0; i < words.length; i++) {
        words[i].el.style.willChange = 'transform, opacity';
        if (words[i].hl) keyIdx = i;
      }

      /* Subrayado slab bajo la palabra clave: se posiciona contra su caja de
         LAYOUT (offset*), no contra la caja visual con transform. */
      var under = document.createElement('div');
      under.style.position = 'absolute';
      under.style.height = '1.1cqw';
      under.style.borderRadius = '2px';
      under.style.background = 'var(--md-sys-color-primary)';
      under.style.transformOrigin = 'left center';
      under.style.transform = 'scaleX(0)';
      under.style.opacity = '0';
      under.style.left = '0';
      under.style.top = '0';
      el.appendChild(under);
      var measured = false, lastW = -1;
      var tOutAt = Infinity;

      function measure() {
        if (keyIdx < 0) return;
        var w = words[keyIdx].el;
        /* Layout puro (offsetLeft/Width): getBoundingClientRect incluiría el
           transform del pop y el subrayado seguiría el scale con jitter. */
        var lw = w.offsetWidth;
        if (!lw) return;
        if (measured && Math.abs(lw - lastW) < 1) return;
        lastW = lw;
        under.style.left = (w.offsetLeft - lw * 0.08) + 'px';
        under.style.top = (w.offsetTop + w.offsetHeight + 2) + 'px';
        under.style.width = (lw * 1.16) + 'px';
        measured = true;
      }

      function paint(t) {
        measure();
        var key = words[keyIdx];

        /* Entrada de la frase + CESIÓN DE ESPACIO: al hacer pop la palabra
           clave, los vecinos se alejan con un micro-desplazamiento (transform
           puro, sin reflow) para que el keyword respire y no los tape. */
        for (var i = 0; i < words.length; i++) {
          var w = words[i];
          var inK = E.quadOut(E.seg(t, p.inAt + i * p.wordStagger, 0.4));
          var base = (1 - inK) * 0.5;
          var dimK = E.emphAccel(E.seg(t, p.popAt + (w === key ? 0 : 0.02), 0.28));
          var dimmed = (i === keyIdx) ? 1 : 1 - (1 - p.dimRest) * dimK;
          var push = 0;
          if (keyIdx >= 0 && i !== keyIdx) {
            var side = i < keyIdx ? -1 : 1;
            push = side * 2.2 * dimK; /* cqw: cubre el crecimiento del scale */
          }
          w.el.style.opacity = String(u.clamp(inK * dimmed, 0, 1));
          w.el.style.transform = 'translate(' + push.toFixed(3) + 'cqw, ' + base.toFixed(3) + 'em)';
        }

        if (key) {
          /* La palabra estalla: escala con resorte pop (overshoot contenido
             para no aplastar a las palabras vecinas). */
          var s = E.spring('pop', t - p.popAt);
          var sc = 1 + 0.18 * s;
          key.el.style.transform = 'scale(' + sc.toFixed(4) + ')';
          key.el.style.transformOrigin = 'center bottom';
          key.el.style.color = t >= p.popAt
            ? 'var(--md-sys-color-primary)'
            : 'var(--md-sys-color-on-surface)';

          /* Subrayado slab: dibujo con recorte en la entrada. */
          var uk = E.expoOut(E.seg(t, p.popAt + 0.08, 0.3));
          under.style.transform = 'scaleX(' + uk.toFixed(4) + ')';
          under.style.opacity = uk > 0 ? '0.9' : '0';
        }

        /* Salida limpia contra el tOut real. */
        if (tOutAt !== Infinity) {
          var ok = E.emphAccel(E.seg(t, tOutAt - 0.3, 0.3));
          if (ok > 0) {
            inner.style.opacity = String(1 - ok);
            inner.style.transform = 'translateY(' + (ok * 2).toFixed(2) + 'cqh)';
          } else {
            inner.style.opacity = '1';
            inner.style.transform = 'none';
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
