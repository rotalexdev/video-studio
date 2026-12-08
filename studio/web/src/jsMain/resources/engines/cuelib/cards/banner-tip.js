/**
 * text/banner-tip — Banner M3 que baja desde arriba: icono, cuerpo y acción.
 *
 * Ocasión narrativa: el "consejo" o el "dato para llevar" de la sección.
 * El banner es la superficie M3 de aviso no-modal: entra, se lee y sale sin
 * robar el plano (a diferencia del dialog, que exige atención total).
 *
 * Secuencia:
 *   1. El banner baja desde -120% con emphasized (la curva de dos segmentos
 *      que frena como contenedor que llega) y asienta con el leve rebote
 *      natural del ease (sin spring: la superficie no rebota).
 *   2. La acción (text button primary) pulsa DOS veces con envelope de
 *      seno (0.9s): la atención va al verbo, no al icono.
 *   3. Salida: sube con emphasized-accelerate contra el tOut real, dejando
 *      el plano limpio para el corte.
 *
 * Sombra level2 (spec de banner elevado sobre contenido), radio 4dp,
 * divider entre cuerpo y acciones — todo del componente m3kit.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'text/banner-tip',
    title: 'Banner Tip',
    category: 'text',
    layer: 'text',
    intent: 'Drop an M3 banner from the top for a tip or takeaway; the action label pulses twice.',
    requires: ['m3kit'],
    params: {
      body: { type: 'string', default: 'Consejo: anclá el hábito a algo que ya hacés. El café de la mañana cuenta.' },
      action: { type: 'string', default: 'PROBAR' },
      icon: { type: 'string', default: 'bulb' },
      top: { type: 'number', default: 8 },
      at: { type: 'number', default: 0.05 },
      size: { type: 'number', default: 3.2, min: 1.5 }
    },
    mount: function (stage, p) {
      if (!window.M3Kit) throw new Error('[banner-tip] requiere m3kit (m3/vendor/mcu.iife.js + m3/m3kit.js)');
      var u = C.util, E = C.Ease, M = window.M3Kit;

      var el = document.createElement('div');
      u.fill(el);
      el.style.pointerEvents = 'none';

      /* Wrapper de escala + anclaje arriba. */
      var scale = document.createElement('div');
      scale.style.fontSize = p.size + 'cqw';
      scale.style.position = 'absolute';
      scale.style.left = '6cqw';
      scale.style.right = '6cqw';
      scale.style.top = p.top + 'cqh';
      scale.style.transform = 'translateY(-140%)';
      scale.style.opacity = '0';
      el.appendChild(scale);

      var banner = M.banner({ icon: p.icon, body: p.body, action: p.action });
      banner.style.boxShadow = 'var(--md-sys-elevation-level2)';
      scale.appendChild(banner);

      var tOutAt = Infinity;

      function paint(t) {
        /* Bajada con emphasized (2 segmentos) + fade corto. */
        var k = E.emphasized(E.seg(t, p.at, 0.5));
        scale.style.transform = 'translateY(' + (-140 * (1 - k)).toFixed(2) + '%)';
        scale.style.opacity = u.clamp(k * 3, 0, 1).toFixed(3);

        /* Acción: dos pulsos de atención (envelope seno, período 0.9s). */
        var acts = banner.querySelector('.m3-banner__actions');
        if (acts) {
          var life = t - (p.at + 0.55);
          var pulse = life > 0 ? Math.max(0, Math.sin(2 * Math.PI * life / 0.9)) : 0;
          acts.style.opacity = (1 - 0.35 * pulse).toFixed(3);
          acts.style.transform = 'translateY(' + (-0.15 * pulse).toFixed(3) + 'em)';
        }

        /* Salida: sube con emphAccel contra el tOut real. */
        if (tOutAt !== Infinity) {
          var ok = E.seg(t, tOutAt - 0.35, 0.35);
          if (ok > 0) {
            scale.style.transform = 'translateY(' + (-140 * E.emphAccel(ok)).toFixed(2) + '%)';
            scale.style.opacity = String(u.clamp(1 - ok * 1.4, 0, 1));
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
