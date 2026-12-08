/**
 * narrative/myth-switch — Mito -> realidad con un Switch M3 como eje.
 *
 * Ocasión narrativa: el gesto clásico de derribar una creencia. El mito
 * arriba (con chip de error-container que dice MITO), el switch M3 centrado,
 * y en flipAt el switch pasa a ON (track primary, thumb on-primary con check
 * del spec) mientras el texto hace un relevo 3D: el mito cae rotateX(-90)
 * y la realidad sube rotateX(90) con emphasized. El chip cambia de familia
 * de color: error-container -> primary-container. Semántica M3 exacta.
 *
 * Secuencia:
 *   1. Bloque mito entra con emphDecel (chip + texto).
 *   2. El switch entra con spring snap y queda respirando levemente
 *      (seno 2.2s, amplitud 1.5%: llama la atención sin gritar).
 *   3. En flipAt: el switch cruza a ON con un pop de escala (1->1.12->1,
 *      spring pop) que vende el clic; cruzado el punto medio del pop, el
 *      relevo 3D de textos arranca (mito cae, realidad sube).
 *   4. La nota de cierre sube; salida contra el tOut real.
 *
 * El thumb del switch del componente cambia por clase (is-on): el pop de
 * escala + el relevo 3D ponen el movimiento que el frame necesita.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'narrative/myth-switch',
    title: 'Myth Switch',
    category: 'narrative',
    layer: 'content',
    intent: 'Flip an M3 switch from myth to fact: the click is the beat, the texts relay in 3D.',
    requires: ['m3kit'],
    params: {
      myth: { type: 'string', default: 'necesitás motivación para empezar' },
      fact: { type: 'string', default: 'empezás aunque no haya motivación' },
      flipAt: { type: 'number', default: 1.5 },
      note: { type: 'string', default: 'la acción viene primera. las ganas, después.' },
      size: { type: 'number', default: 3.3, min: 1.5 }
    },
    mount: function (stage, p) {
      if (!window.M3Kit) throw new Error('[myth-switch] requiere m3kit (m3/vendor/mcu.iife.js + m3/m3kit.js)');
      var u = C.util, E = C.Ease, M = window.M3Kit;

      var el = document.createElement('div');
      u.fill(el);
      el.style.display = 'flex';
      el.style.alignItems = 'center';
      el.style.justifyContent = 'center';
      el.style.padding = '9cqw';

      var scale = document.createElement('div');
      scale.style.fontSize = p.size + 'cqw';
      scale.style.width = '100%';
      scale.style.maxWidth = '21em';
      scale.style.display = 'flex';
      scale.style.flexDirection = 'column';
      scale.style.alignItems = 'center';
      scale.style.gap = '1.6em';
      scale.style.perspective = '600px';
      el.appendChild(scale);

      /* Bloque de texto con chip semántico (MITO error / REALIDAD primary). */
      function block(kind) {
        var box = document.createElement('div');
        box.style.position = 'absolute';
        box.style.inset = '0';
        box.style.display = 'flex';
        box.style.flexDirection = 'column';
        box.style.alignItems = 'center';
        box.style.gap = '0.9em';
        box.style.backfaceVisibility = 'hidden';

        var chipTag = document.createElement('span');
        chipTag.style.display = 'inline-flex';
        chipTag.style.padding = '0.3em 0.9em';
        chipTag.style.borderRadius = '999px';
        chipTag.style.font = 'var(--md-sys-typescale-label-large)';
        chipTag.style.letterSpacing = '0.08em';
        if (kind === 'myth') {
          chipTag.style.background = 'var(--md-sys-color-error-container)';
          chipTag.style.color = 'var(--md-sys-color-on-error-container)';
          chipTag.textContent = 'MITO';
        } else {
          chipTag.style.background = 'var(--md-sys-color-primary-container)';
          chipTag.style.color = 'var(--md-sys-color-on-primary-container)';
          chipTag.textContent = 'REALIDAD';
        }
        box.appendChild(chipTag);

        var txt = document.createElement('div');
        txt.style.font = 'var(--md-sys-typescale-title-medium)';
        txt.style.letterSpacing = 'var(--md-sys-typescale-title-medium-letter-spacing)';
        txt.style.color = 'var(--md-sys-color-on-surface)';
        txt.style.textAlign = 'center';
        txt.style.lineHeight = '1.35';
        txt.textContent = kind === 'myth' ? p.myth : p.fact;
        box.appendChild(txt);
        return box;
      }

      /* Escenario del texto: altura fija (2 filas máx), relevo por rotateX. */
      var textStage = document.createElement('div');
      textStage.style.position = 'relative';
      textStage.style.width = '100%';
      textStage.style.height = '5.2em';
      var mythB = block('myth');
      var factB = block('fact');
      factB.style.transform = 'rotateX(90deg)';
      factB.style.opacity = '0';
      textStage.appendChild(mythB);
      textStage.appendChild(factB);
      scale.appendChild(textStage);

      /* Switch M3 grande. */
      var sw = M.switchEl({ on: false });
      sw.el.style.fontSize = '1.15em';
      sw.el.style.opacity = '0';
      scale.appendChild(sw.el);

      /* Nota de cierre. */
      var noteEl = document.createElement('div');
      noteEl.style.font = 'var(--md-sys-typescale-body-medium)';
      noteEl.style.letterSpacing = 'var(--md-sys-typescale-body-medium-letter-spacing)';
      noteEl.style.color = 'var(--md-sys-color-on-surface-variant)';
      noteEl.style.textAlign = 'center';
      noteEl.textContent = p.note;
      noteEl.style.opacity = '0';
      scale.appendChild(noteEl);

      var tOutAt = Infinity;

      function paint(t) {
        /* Mito: chip + texto entran juntos. */
        var inK = E.emphDecel(E.seg(t, 0.04, 0.36));
        mythB.style.opacity = inK.toFixed(3);
        mythB.style.transform = 'translateY(' + ((1 - inK) * 0.8).toFixed(3) + 'em)';

        /* Switch: snap + respiración suave. */
        var sk = E.spring('snap', E.seg(t, 0.25, 0.6));
        var breathe = 1 + 0.015 * Math.sin(2 * Math.PI * u.clamp((t - 0.9) / 2.2, 0, 100));
        sw.el.style.opacity = String(u.clamp(sk * 2, 0, 1));
        sw.el.style.transform = 'scale(' + (0.85 + 0.15 * sk).toFixed(4) + ')';

        /* Flip: cruce a ON + pop físico del clic (seno medio, 0.5s). */
        var on = t >= p.flipAt;
        var clickPulse = on ? Math.sin(Math.PI * u.clamp((t - p.flipAt) / 0.5, 0, 1)) : 0;
        sw.set(on);
        sw.el.style.transform = 'scale(' + ((0.85 + 0.15 * sk) * (1 + 0.12 * clickPulse) * breathe).toFixed(4) + ')';

        /* Relevo 3D de textos (arranca a mitad del pop del switch). */
        var relay = E.emphasized(E.seg(t, p.flipAt + 0.18, 0.5));
        var relOn = relay > 0.001;
        if (relOn) {
          mythB.style.opacity = (1 - relay).toFixed(3);
          mythB.style.transform = 'rotateX(' + (-90 * relay).toFixed(2) + 'deg) translateY(' + (-0.3 * relay).toFixed(3) + 'em)';
          factB.style.opacity = relay.toFixed(3);
          factB.style.transform = 'rotateX(' + (90 * (1 - relay)).toFixed(2) + 'deg) translateY(' + (0.3 * relay).toFixed(3) + 'em)';
        }

        /* Nota. */
        var nk = E.emphDecel(E.seg(t, p.flipAt + 0.7, 0.4));
        noteEl.style.opacity = nk.toFixed(3);
        noteEl.style.transform = 'translateY(' + ((1 - nk) * 0.5).toFixed(3) + 'em)';

        /* Salida. */
        if (tOutAt !== Infinity) {
          var ok = E.seg(t, tOutAt - 0.3, 0.3);
          if (ok > 0) {
            scale.style.opacity = String(1 - ok);
            scale.style.transform = 'translateY(' + (-E.emphAccel(ok) * 1.2).toFixed(3) + 'em)';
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
