/**
 * narrative/definition-card — Tarjeta editorial "de diccionario". El contraste
 * calmado del lote: sin slam, todo entrada de papel.
 *
 * Choreography:
 *   1. The card rises 3.5cqh with emphasized-decelerate and a soft shadow.
 *   2. Tag row first (uppercase micro-type with a tertiary dot), then the
 *      word lands char by char (expo.out, 35ms stagger).
 *   3. A short rule draws (scaleX expo.out) under the word.
 *   4. Definition rises blur -> sharp (emphasized-decelerate); the example
 *      closes the card with a tertiary bar growing (scaleY) beside it.
 *   5. Exit: the card rises and fades against the real tOut.
 *
 * M3 semantics: surface-container card, on-surface text, tertiary only as
 * the two small accents (dot + bar). Quiet by design.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'narrative/definition-card',
    title: 'Definition Card',
    category: 'narrative',
    layer: 'content',
    intent: 'Define a concept dictionary-style: word, tag, definition and a closing example — the calm card between loud beats.',
    params: {
      word: { type: 'string', default: 'DISCIPLINA' },
      tag: { type: 'string', default: 'sustantivo · de sistema' },
      definition: { type: 'string', default: 'Hacer lo que decidiste incluso cuando ya no querés hacerlo.' },
      example: { type: 'string', default: 'No necesito ganas. Tengo un sistema.' },
      size: { type: 'number', default: 0, min: 0 }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease, T = C.Text;
      var el = document.createElement('div');
      u.fill(el);
      el.style.display = 'flex';
      el.style.alignItems = 'center';
      el.style.justifyContent = 'center';
      el.style.padding = '7cqw';
      el.style.opacity = '0';

      var card = document.createElement('div');
      card.style.width = '86cqw';
      card.style.background = 'var(--md-sys-color-surface-container)';
      card.style.borderRadius = '4.5cqw';
      card.style.padding = '7.5cqw 7cqw';
      card.style.boxShadow = '0 1.4cqh 5cqw color-mix(in oklab, var(--md-sys-color-shadow) 24%, transparent)';
      card.style.display = 'flex';
      card.style.flexDirection = 'column';
      card.style.gap = '2.2cqh';
      el.appendChild(card);

      /* Tag row. */
      var tagRow = document.createElement('div');
      tagRow.style.display = 'flex';
      tagRow.style.alignItems = 'center';
      tagRow.style.gap = '2cqw';
      tagRow.style.opacity = '0';
      var dot = document.createElement('div');
      dot.style.width = '1.4cqw'; dot.style.height = '1.4cqw';
      dot.style.borderRadius = '50%';
      dot.style.background = 'var(--md-sys-color-tertiary)';
      tagRow.appendChild(dot);
      var tag = document.createElement('div');
      tag.style.fontFamily = 'var(--cl-font-body)';
      tag.style.fontSize = '3cqw';
      tag.style.fontWeight = '700';
      tag.style.letterSpacing = '0.16em';
      tag.style.textTransform = 'uppercase';
      tag.style.color = 'var(--md-sys-color-on-surface-variant)';
      tag.textContent = String(p.tag).toLowerCase();
      tagRow.appendChild(tag);
      card.appendChild(tagRow);

      /* Word. */
      var word = document.createElement('div');
      var len = Math.max(4, String(p.word).replace(/\s+/g, '').length);
      var fs = p.size > 0 ? p.size : Math.min(13, 76 / (0.6 * len));
      word.style.fontFamily = 'var(--cl-font-display)';
      word.style.fontSize = fs.toFixed(2) + 'cqw';
      word.style.lineHeight = '1.04';
      word.style.letterSpacing = '0.015em';
      word.style.color = 'var(--md-sys-color-on-surface)';
      word.style.textTransform = 'uppercase';
      card.appendChild(word);
      var chars = T.splitChars(word, String(p.word).toUpperCase());

      /* Rule. */
      var ruleWrap = document.createElement('div');
      ruleWrap.style.position = 'relative'; /* containing block for u.fill */
      ruleWrap.style.width = '20cqw';
      ruleWrap.style.height = '0.7cqw';
      ruleWrap.style.overflow = 'hidden';
      var rule = document.createElement('div');
      u.fill(rule);
      rule.style.background = 'var(--md-sys-color-tertiary)';
      rule.style.borderRadius = '999px';
      rule.style.transformOrigin = 'left';
      rule.style.transform = 'scaleX(0)';
      ruleWrap.appendChild(rule);
      card.appendChild(ruleWrap);

      /* Definition. */
      var def = document.createElement('div');
      def.style.fontFamily = 'var(--cl-font-body)';
      def.style.fontSize = '4.5cqw';
      def.style.fontWeight = '400';
      def.style.lineHeight = '1.55';
      def.style.color = 'var(--md-sys-color-on-surface)';
      def.style.opacity = '0';
      def.textContent = p.definition;
      card.appendChild(def);

      /* Example with a growing tertiary bar. */
      var exRow = document.createElement('div');
      exRow.style.display = 'flex';
      exRow.style.gap = '3cqw';
      exRow.style.alignItems = 'stretch';
      exRow.style.opacity = '0';
      var exBar = document.createElement('div');
      exBar.style.width = '0.8cqw';
      exBar.style.borderRadius = '999px';
      exBar.style.background = 'var(--md-sys-color-tertiary-container)';
      exBar.style.transformOrigin = 'top';
      exBar.style.transform = 'scaleY(0)';
      exRow.appendChild(exBar);
      var ex = document.createElement('div');
      ex.style.fontFamily = 'var(--cl-font-body)';
      ex.style.fontSize = '3.9cqw';
      ex.style.fontWeight = '600';
      ex.style.lineHeight = '1.5';
      ex.style.color = 'var(--md-sys-color-on-surface-variant)';
      ex.textContent = '\u00AB' + p.example + '\u00BB';
      exRow.appendChild(ex);
      card.appendChild(exRow);

      var tOutAt = Infinity;
      var wordEnd = 0.22 + chars.length * 0.035;

      function paint(t) {
        var inK = E.emphDecel(E.seg(t, 0, 0.42));
        var okAll = tOutAt === Infinity ? 0 : E.seg(t, tOutAt - 0.32, 0.32);
        el.style.opacity = String(u.clamp(inK * (1 - okAll), 0, 1));
        card.style.transform = 'translateY(' + ((1 - inK) * 3.5 + okAll * 2.6).toFixed(3) + 'cqh)';

        tagRow.style.opacity = E.quadOut(E.seg(t, 0.1, 0.22)).toFixed(3);

        for (var i = 0; i < chars.length; i++) {
          var k = E.expoOut(E.seg(t, 0.22 + i * 0.035, 0.4));
          chars[i].el.style.opacity = String(u.clamp(k * 1.4, 0, 1));
          chars[i].el.style.transform = 'translateY(' + ((1 - k) * 0.7).toFixed(3) + 'em)';
        }

        rule.style.transform = 'scaleX(' + E.expoOut(E.seg(t, wordEnd, 0.3)).toFixed(4) + ')';

        var dk = E.emphDecel(E.seg(t, wordEnd + 0.12, 0.4));
        def.style.opacity = dk.toFixed(3);
        def.style.transform = 'translateY(' + ((1 - dk) * 1.2).toFixed(3) + 'cqh)';
        def.style.filter = 'blur(' + ((1 - dk) * 4).toFixed(2) + 'px)';

        var ek = E.emphDecel(E.seg(t, wordEnd + 0.4, 0.4));
        exRow.style.opacity = ek.toFixed(3);
        exBar.style.transform = 'scaleY(' + E.cubicOut(E.seg(t, wordEnd + 0.4, 0.35)).toFixed(4) + ')';
      }
      return {
        el: el,
        seek: paint,
        setTimeWindow: function (tIn, tOut) { tOutAt = tOut; }
      };
    }
  });
})(window.CueLib);
