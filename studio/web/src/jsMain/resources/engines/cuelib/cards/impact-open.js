/**
 * text/impact-open — Título de impacto para el hook (0-3s del video).
 *
 * Secuencia coreografiada:
 *   1. Flash de marca: la pantalla destella en primary por ~0.35s (expo.out),
 *      antes de que la palabra aterrice. Impacto sin gritar.
 *   2. La palabra (Anton) sube CARÁCTER por carácter con expo.out y stagger
 *      de 26ms; cada carácter entra con una micro-rotación que se endereza.
 *   3. El bloque entero asienta con resorte `snap` (1.5% de overshoot) para
 *      dar peso físico, mientras el flash ya se está disolviendo.
 *   4. Bajo la palabra se dibuja una barra tertiary (scaleX, expo.out) y
 *      debajo sube un subtítulo Inter con desenfoque que se disipa.
 *   5. Salida: el bloque sube y se apaga con emphasized-accelerate contra el
 *      tOut real (setTimeWindow), dejando el plano limpio para el corte.
 *
 * El tamaño de la palabra se autoajusta al largo del texto (cap ~24cqw).
 * Colores: primary/on-primary para el flash, on-surface para el texto.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'text/impact-open',
    title: 'Impact Open',
    category: 'text',
    layer: 'text',
    intent: 'Open the video with a brand flash and a giant word that lands char by char, for the first 0-3s hook.',
    params: {
      text: { type: 'string', default: 'DISCIPLINA' },
      sub: { type: 'string', default: 'no es un don. es un método.' },
      flashDur: { type: 'number', default: 0.4, min: 0.1 },
      charStagger: { type: 'number', default: 0.026, min: 0.005 },
      charDur: { type: 'number', default: 0.5, min: 0.1 },
      subAt: { type: 'number', default: 0.5, min: 0 }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease, T = C.Text;
      var el = document.createElement('div');
      u.fill(el);

      /* Capa 1: flash de marca. */
      var flash = document.createElement('div');
      u.fill(flash);
      flash.style.background = 'var(--md-sys-color-primary)';
      flash.style.opacity = '0';
      el.appendChild(flash);

      /* Capa 2: bloque tipográfico centrado. */
      var block = document.createElement('div');
      block.style.position = 'absolute';
      block.style.inset = '0';
      block.style.display = 'flex';
      block.style.flexDirection = 'column';
      block.style.alignItems = 'center';
      block.style.justifyContent = 'center';
      block.style.gap = '2.4cqh';
      block.style.padding = '8cqw';
      block.style.opacity = '0';
      el.appendChild(block);

      var word = document.createElement('div');
      word.style.fontFamily = 'var(--cl-font-display)';
      var len = Math.max(3, String(p.text).replace(/\s+/g, '').length);
      var fs = Math.min(26, 94 / (0.58 * len));
      word.style.fontSize = fs.toFixed(2) + 'cqw';
      word.style.lineHeight = '1.05';
      word.style.letterSpacing = '0.015em';
      word.style.color = 'var(--md-sys-color-on-surface)';
      word.style.textTransform = 'uppercase';
      word.style.textAlign = 'center';
      word.style.textShadow = '0 0.4cqh 2.4cqw color-mix(in oklab, var(--md-sys-color-shadow) 22%, transparent)';
      block.appendChild(word);

      var chars = T.splitChars(word, String(p.text).toUpperCase());

      /* Barra terciaria bajo la palabra. */
      var barWrap = document.createElement('div');
      barWrap.style.position = 'relative';
      barWrap.style.width = '46cqw';
      barWrap.style.height = '1cqw';
      barWrap.style.overflow = 'hidden';
      var bar = document.createElement('div');
      u.fill(bar);
      bar.style.background = 'var(--md-sys-color-tertiary)';
      bar.style.borderRadius = '999px';
      bar.style.transformOrigin = 'center';
      bar.style.transform = 'scaleX(0)';
      barWrap.appendChild(bar);
      block.appendChild(barWrap);

      /* Subtítulo. */
      var sub = document.createElement('div');
      sub.style.fontFamily = 'var(--cl-font-body)';
      sub.style.fontSize = '4.4cqw';
      sub.style.fontWeight = '600';
      sub.style.color = 'var(--md-sys-color-on-surface-variant)';
      sub.style.textAlign = 'center';
      sub.style.letterSpacing = '0.01em';
      sub.textContent = p.sub;
      block.appendChild(sub);

      var tOutAt = Infinity;

      function paint(t) {
        /* Flash: enciende casi instantáneo, disuelve con expo.out. */
        var fk = 1 - E.expoOut(E.seg(t, 0.02, p.flashDur));
        flash.style.opacity = fk.toFixed(3);

        /* Bloque: micro-fade + resorte snap de asentamiento. */
        var bk = E.seg(t, 0.04, 0.25, E.quadOut);
        var s = E.spring('snap', t);
        block.style.opacity = bk.toFixed(3);
        block.style.transform = 'scale(' + (0.9 + 0.1 * Math.min(1.12, s)).toFixed(4) + ')';

        /* Caracteres: subida con expo.out + rotación enderezándose. */
        for (var i = 0; i < chars.length; i++) {
          var k = E.expoOut(E.seg(t, 0.08 + i * p.charStagger, p.charDur));
          var y = (1 - k) * 1.1; /* em */
          chars[i].el.style.opacity = String(u.clamp(k * 1.4, 0, 1));
          chars[i].el.style.transform = 'translateY(' + y.toFixed(3) + 'em) rotate(' + ((1 - k) * 7).toFixed(2) + 'deg)';
        }

        /* Barra: dibujo rápido al terminar los caracteres. */
        var barStart = 0.08 + chars.length * p.charStagger + 0.05;
        bar.style.transform = 'scaleX(' + E.seg(t, barStart, 0.32, E.expoOut).toFixed(4) + ')';

        /* Sub: sube y desenfoca hacia nítido. */
        var sk = E.emphDecel(E.seg(t, p.subAt, 0.4));
        sub.style.opacity = sk.toFixed(3);
        sub.style.transform = 'translateY(' + ((1 - sk) * 1.2).toFixed(3) + 'em)';
        sub.style.filter = 'blur(' + ((1 - sk) * 6).toFixed(2) + 'px)';

        /* Salida: sube y se apaga en los últimos 0.35s del cue. */
        if (tOutAt !== Infinity) {
          var ok = E.seg(t, tOutAt - 0.35, 0.35);
          if (ok > 0) {
            block.style.opacity = String(u.clamp(bk * (1 - ok), 0, 1));
            block.style.transform = 'scale(' + (0.9 + 0.1 * Math.min(1.12, s)).toFixed(4) + ') translateY(' + (-E.emphAccel(ok) * 5).toFixed(3) + 'cqh)';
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
