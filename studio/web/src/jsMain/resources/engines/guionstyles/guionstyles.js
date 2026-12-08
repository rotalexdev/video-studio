/**
 * guionstyles — script style engine for the faceless matrix.
 *
 * Six narrative styles as DATA. Each style is a beat skeleton with:
 *   - role + time fraction (outlines are computed frame-exact at 30fps)
 *   - suggested `on_screen` card ids from the cuelib registry
 *   - writing rules the validator enforces
 *
 * A script carries beats: { id, voz (voice-over text), on_screen (cuelib card
 * id), stack (optional: MORE cuelib card ids mounted SIMULTANEOUSLY in the same
 * window — emphasis/camera layers under the main card; the style declares it
 * when a beat needs dim/camera + content at once), broll (b-roll description),
 * on_text (the phrase/number shown on screen), tIn, tOut }. That is the same
 * contract fábrica-de-guiones feeds cuelib with.
 *
 * Note: the style `on_screen` arrays are FALLBACKS (first = default), not
 * stacks — planCues mounts ONE main card per beat unless `stack` is present.
 *
 * Hard rules (same house style as cuelib / m3kit / captionkit / posterkit):
 *   - Determinism: outlines and cue plans are pure functions of their inputs.
 *     All times snap to the 30fps frame grid; exports sort keys in fixed order.
 *   - No design tokens here: this engine is DATA + math, zero colors, zero DOM.
 *   - Works in browser (window.GuionStyles) and Node (module.exports).
 */
(function (root) {
  'use strict';

  var VERSION = '0.1.0';
  var FPS = 30;
  var FRAME = 1 / FPS;

  /* ------------------------------------------------------------------ *
   *  Voice speeds (words per minute). EDITABLE DATA, not physics: the
   *  authoritative table is voces.yml (pending colab-farm). Defaults are
   *  conservative TTS es-419 speeds; the forja exposes them as inputs.
   * ------------------------------------------------------------------ */
  var VOICES = {
    em_alex: { label: 'Alex — feroz', wpm: 166 },
    em_santa: { label: 'Santa — estoica', wpm: 150 },
    ef_dora: { label: 'Dora — riqueza', wpm: 156 }
  };

  var DEFAULT_WPM = 155;
  /* tolerance band for words-per-second inside a beat window */
  var WPS_MIN = 0.72; /* below this the voice is dead air */
  var WPS_MAX = 1.18; /* above this the voice is rushing */
  var HOOK_MAX = 3.0; /* seconds; hook beat must not exceed */
  var SENTENCE_MAX = 16; /* words per sentence for legible VO */
  var HOOK_SENTENCE_MAX = 12; /* first sentence must punch */
  var VALID_CARDS = null; /* injected via loadRegistry() */

  /* ------------------------------------------------------------------ *
   *  Text utilities (deterministic, locale es-AR)
   * ------------------------------------------------------------------ */
  function countWords(text) {
    if (!text) return 0;
    var m = String(text).trim().match(/[^\s]+/g);
    return m ? m.length : 0;
  }

  function sentences(text) {
    if (!text) return [];
    var s = String(text);
    var out = [];
    var cur = '';
    /* manual split that supports [".", "!", "?", "…"] followed by space/EOL
       (lookbehind is unavailable in older engines; keep it portable) */
    for (var i = 0; i < s.length; i++) {
      var ch = s[i];
      cur += ch;
      if ((ch === '.' || ch === '!' || ch === '?' || ch === '…') &&
          (i + 1 >= s.length || s[i + 1] === ' ' || s[i + 1] === '\n')) {
        /* avoid cutting inside "3. de la tarde" style ordinals: require next
           word to start uppercase or the sentence to be long enough */
        var rest = s.slice(i + 2);
        if (rest && /^[a-záéíóúñü]/.test(rest) && countWords(cur) <= 5) {
          continue; /* likely an abbreviation or ordinal, keep going */
        }
        out.push(cur.trim());
        cur = '';
      }
    }
    if (cur.trim()) out.push(cur.trim());
    return out;
  }

  var EMOJI_RE = /[\u{1F000}-\u{1FAFF}\u{2600}-\u{27BF}\u{FE0F}]/u;

  /* "9 de cada 10", "73%", "2.400", "$1200" -> { value, suffix } */
  function extractNumber(text) {
    if (!text) return null;
    var m = String(text).match(/(\d[\d.,]*)\s*%?/);
    if (!m) return null;
    var raw = m[1];
    var hasPct = /%/.test(String(text).slice(String(text).indexOf(m[1]), String(text).indexOf(m[1]) + m[1].length + 2));
    raw = raw.replace(/\.(?=\d{3}\b)/g, '').replace(',', '.');
    var value = parseFloat(raw);
    if (!isFinite(value)) return null;
    return { value: value, suffix: hasPct ? '%' : '' };
  }

  /* short on-screen phrase: first N words */
  function shortPhrase(text, n) {
    if (!text) return '';
    var w = String(text).trim().split(/\s+/);
    return w.slice(0, n).join(' ');
  }

  function snap(t) {
    /* snap seconds to the frame grid; avoids float dust in exports */
    return Math.round(Math.round(t / FRAME) * FRAME * 1000) / 1000;
  }

  /* ------------------------------------------------------------------ *
   *  The six styles.
   *
   *  beat spec: {
   *    id, rol (es label), frac, energia 0..1,
   *    on_screen: [cardId, ...fallbacks] — first entry is the default,
   *    broll: true|false (does this beat demand a b-roll cue),
   *    voz: template voice-over (demo copy, rotulado),
   *    on_text: template on-screen text,
   *    reglas: [writing rules specific to this beat (es)]
   *  }
   * ------------------------------------------------------------------ */
  var STYLES = [
    {
      id: 'story-turn',
      nombre: 'Relato con giro',
      resumen: 'Escena concreta, tensión que sube, un giro que nadie esperaba y la lección operativa. La retención vive en el giro.',
      duraciones: { min: 22, max: 42, ideal: 30 },
      cta: 'suave',
      reglas: [
        'El hook es una ESCENA, no una tesis: lugar + acción concreta en la primera oración.',
        'La tensión complica sin resolver: nada de datos de cierre en el medio.',
        'El giro reencuadra todo lo anterior en una sola frase.',
        'La lección es una regla aplicable hoy, no una reflexión abstracta.',
        'El CTA es suave: invita, no vende.'
      ],
      beats: [
        { id: 'hook', rol: 'Hook de escena', frac: 0.10, energia: 0.85,
          on_screen: ['text/impact-open', 'text/word-rise'], broll: true,
          voz: 'Martes, tres de la tarde. Segundo intento del día.',
          on_text: '3 DE LA TARDE',
          reglas: ['Escena con hora y lugar. Máximo 2 oraciones.', 'Nada de promesas todavía.'] },
        { id: 'tension', rol: 'Tensión', frac: 0.28, energia: 0.6,
          on_screen: ['emphasis/spotlight-dim', 'camera/slow-push'],
          stack: ['emphasis/spotlight-dim', 'camera/slow-push'], broll: false,
          voz: 'El problema no era la falta de ganas. Era arrancar desde cero, todos los días, sin nada acumulado.',
          on_text: 'EMPEZAR DE CERO, TODOS LOS DÍAS',
          reglas: ['Complica el problema, no lo resuelvas.', 'Usá "vos": el espectador tiene que verse dentro.'] },
        { id: 'turn', rol: 'Giro', frac: 0.18, energia: 1.0,
          on_screen: ['emphasis/hand-circle', 'text/quote-card'], broll: false,
          voz: 'Cambié una sola pregunta. Dejé de medir ganas y empecé a medir sistema.',
          on_text: '¿QUÉ SISTEMA ME SOSTIENE?',
          reglas: ['El giro cabe en una frase memorable.', 'Es el punto más alto de energía del guion.'] },
        { id: 'lesson', rol: 'Lección', frac: 0.28, energia: 0.7,
          on_screen: ['text/word-rise', 'text/keyword-pop'], broll: false,
          voz: 'Un sistema no depende de cómo te levantaste. Decide por vos antes de que le preguntes a tu ánimo.',
          on_text: 'EL SISTEMA DECIDE POR VOS',
          reglas: ['Regla aplicable hoy, en presente.', 'Cerrá la lección en una oración corta.'] },
        { id: 'cta', rol: 'CTA suave', frac: 0.16, energia: 0.55,
          on_screen: ['host/follow-cta', 'transition/color-slam'], broll: false,
          voz: 'Si esto te resonó, seguí la cuenta: una pieza por día, sin humo.',
          on_text: 'SEGUÍ LA CUENTA',
          reglas: ['Invitación discreta, máx. 2 oraciones.', 'Mencioná la promesa de la cuenta (constancia).'] }
      ]
    },
    {
      id: 'myth-tear',
      nombre: 'Mito desarmado',
      resumen: 'Abrís con la frase que todos repiten, la desarmás con un dato duro y dejás instalada la regla que sí funciona.',
      duraciones: { min: 20, max: 34, ideal: 26 },
      cta: 'obligatorio',
      reglas: [
        'El hook ES el mito, dicho con confianza: el espectador tiene que sentirse identificado.',
        'El dato debe ser contrastable y concreto (número, unidad, marco).',
        'La verdad operativa reemplaza al mito: una regla para hoy.',
        'CTA fuerte pero honesto: nada de "cambia tu vida en 5 minutos".'
      ],
      beats: [
        { id: 'hook-mito', rol: 'El mito', frac: 0.11, energia: 0.9,
          on_screen: ['text/impact-open', 'transition/color-slam'], broll: true,
          voz: 'Si querés, podés. La motivación es todo.',
          on_text: 'SI QUERÉS, PODÉS',
          reglas: ['Repetí el mito sin ironía en el hook.', 'Máximo 2 oraciones.'] },
        { id: 'porque-falla', rol: 'Por qué falla', frac: 0.21, energia: 0.65,
          on_screen: ['narrative/duel-split', 'emphasis/strike-swap'], broll: false,
          voz: 'La motivación es un estado. Y los estados bajan: sin ganas, el plan se derrumba.',
          on_text: 'MOTIVACIÓN VS ESTRUCTURA',
          reglas: ['Nombrá el mecanismo exacto de la falla.', 'Sin datos todavía: acá va el argumento.'] },
        { id: 'dato', rol: 'El dato que desmonta', frac: 0.22, energia: 0.95,
          on_screen: ['data/unit-grid', 'data/counter-roll'], broll: true,
          voz: '9 de cada 10 abandonos caen en la semana dos. No falla la voluntad.',
          on_text: '9 DE CADA 10 EN LA SEMANA 2',
          reglas: ['Un dato, una unidad, cero ambigüedad.', 'El dato tiene que APUNTAR al mito, no flotar.'] },
        { id: 'verdad', rol: 'La verdad operativa', frac: 0.28, energia: 0.75,
          on_screen: ['narrative/definition-card', 'emphasis/strike-swap'], broll: false,
          voz: 'Lo que sostiene conductas es la estructura: misma hora, mismo lugar, mínimo viable. La disciplina no se negocia.',
          on_text: 'DISCIPLINA: ESTRUCTURA QUE NO SE NEGOCIA',
          reglas: ['Una regla concreta para aplicar hoy.', 'Podés tachar el mito y dejar la verdad en pantalla.'] },
        { id: 'cta', rol: 'CTA', frac: 0.18, energia: 0.9,
          on_screen: ['transition/color-slam', 'host/follow-cta'], broll: false,
          voz: 'Si tu plan depende de las ganas, no es un plan. Seguí la cuenta.',
          on_text: 'ARREGLÁ LA ESTRUCTURA',
          reglas: ['Frase de cierre con filo, luego invitación.', 'Máximo 3 oraciones.'] }
      ]
    },
    {
      id: 'stat-rush',
      nombre: 'Ráfaga de datos',
      resumen: 'Cinco datos encadenados que golpean sin respiro, y un cierre que les da sentido. Cada dato tiene su pantalla propia.',
      duraciones: { min: 20, max: 34, ideal: 28 },
      cta: 'obligatorio',
      reglas: [
        'Cada dato tiene número + unidad + marco ("de cada 10", "%", "veces").',
        'Nada de interpretar entre datos: el ritmo manda, la interpretación va al cierre.',
        'Los datos escalan: cada uno tiene que doler un poco más que el anterior.',
        'El cierre convierte la lista en UNA conclusión accionable.'
      ],
      beats: [
        { id: 'hook-num', rol: 'Primer dato brutal', frac: 0.10, energia: 1.0,
          on_screen: ['transition/color-slam', 'data/counter-roll'], broll: true,
          voz: 'El 92 se evapora en 48 horas.',
          on_text: '92%',
          reglas: ['Primer dato: número redondo, impacto inmediato.', 'Máximo 1 oración.'] },
        { id: 'dato-2', rol: 'Dato dos', frac: 0.17, energia: 0.8,
          on_screen: ['data/stat-card', 'data/bar-rise'], broll: false,
          voz: 'Solo 12 se combaten con repaso. Las otras 36, con práctica real.',
          on_text: '36',
          reglas: ['Dato comparativo (a vs b).', 'Que escale respecto al anterior.'] },
        { id: 'dato-3', rol: 'Dato tres', frac: 0.17, energia: 0.85,
          on_screen: ['data/unit-grid', 'data/sparkline-metric'], broll: false,
          voz: '9 de cada 10 que no practican, repiten desde cero al mes siguiente.',
          on_text: '9 DE CADA 10',
          reglas: ['Dato con fracción humana (x de cada y).', 'Seguí escalando el costo.'] },
        { id: 'dato-4', rol: 'Dato cuatro', frac: 0.17, energia: 0.9,
          on_screen: ['data/counter-roll', 'data/stat-card'], broll: false,
          voz: 'Resultado: 4 veces más tiempo para el mismo aprendizaje, solo por no aplicarlo.',
          on_text: '×4',
          reglas: ['Último dato, el más caro.', 'Una sola oración, puntilloza.'] },
        { id: 'cierre', rol: 'Qué significa todo esto', frac: 0.24, energia: 0.65,
          on_screen: ['emphasis/spotlight-dim', 'text/keyword-pop'],
          stack: ['emphasis/spotlight-dim', 'text/keyword-pop'], broll: false,
          voz: 'La diferencia no la hace aprender más rápido. La hace aplicar antes de que se enfríe.',
          on_text: 'APLICAR ANTES',
          reglas: ['Convertí la lista en UNA regla.', 'Tono un punto más calmado: respiro antes del CTA.'] },
        { id: 'cta', rol: 'CTA', frac: 0.15, energia: 0.95,
          on_screen: ['transition/color-slam', 'host/follow-cta'], broll: false,
          voz: 'Aplicá esto hoy. Seguila y no pierdas el hilo.',
          on_text: 'APLICÁ HOY',
          reglas: ['CTA directo, ligado a la conclusión.', 'Máximo 2 oraciones.'] }
      ]
    },
    {
      id: 'method-steps',
      nombre: 'Método en pasos',
      resumen: 'Promesa medible, tres pasos con micro-evidencia y un cierre que muestra el progreso. El espectador se va con un plan.',
      duraciones: { min: 26, max: 44, ideal: 34 },
      cta: 'obligatorio',
      reglas: [
        'La promesa es medible (qué, cuánto, en cuánto tiempo).',
        'Cada paso cabe en una acción concreta de hoy.',
        'Cada paso lleva micro-evidencia (por qué funciona, en una oración).',
        'El cierre repite la promesa cumplida, no introduce nada nuevo.'
      ],
      beats: [
        { id: 'promesa', rol: 'Promesa', frac: 0.08, energia: 0.9,
          on_screen: ['text/impact-open', 'transition/shape-wipe'], broll: true,
          voz: 'Rutina firme en 7 días. Tres pasos.',
          on_text: 'RUTINA EN 7 DÍAS',
          reglas: ['Promesa con número y plazo.', 'Máximo 2 oraciones.'] },
        { id: 'paso-1', rol: 'Paso 1', frac: 0.23, energia: 0.7,
          on_screen: ['data/step-line', 'narrative/definition-card'], broll: false,
          voz: 'Fijá la hora, no la duración. La hora ancla la rutina al día y te saca la decisión de encima.',
          on_text: '1. FIJÁ LA HORA',
          reglas: ['Acción concreta de hoy.', 'Micro-evidencia en el mismo beat.'] },
        { id: 'paso-2', rol: 'Paso 2', frac: 0.23, energia: 0.7,
          on_screen: ['narrative/definition-card', 'emphasis/hand-circle'], broll: false,
          voz: 'Paso dos, mínimo viable: diez minutos cuentan. Lo que sostenés en el piso bajo, después lo escalás.',
          on_text: '2. MÍNIMO VIABLE',
          reglas: ['Acción + por qué funciona.', 'Cerrá con una regla corta.'] },
        { id: 'paso-3', rol: 'Paso 3', frac: 0.23, energia: 0.7,
          on_screen: ['text/banner-tip', 'emphasis/hand-circle'], broll: false,
          voz: 'Marcá el día en la misma vista, todos los días. El calendario visible reemplaza a la fuerza de voluntad.',
          on_text: '3. MARCÁ EL DÍA',
          reglas: ['Acción cotidiana y observable.', 'Última micro-evidencia.'] },
        { id: 'cierre-cta', rol: 'Cierre + CTA', frac: 0.23, energia: 0.85,
          on_screen: ['data/progress-ring', 'host/follow-cta'], broll: false,
          voz: 'Día 7: la rutina ya decide sola. Si querés el método completo, seguí la cuenta.',
          on_text: 'DÍA 7',
          reglas: ['Progreso visible (día 7 de 7).', 'CTA ligado al método completo.'] }
      ]
    },
    {
      id: 'objection-chat',
      nombre: 'Objeción del chat',
      resumen: 'Un comentario real pone la objeción en pantalla, la respuesta se arma en capas y la prueba cierra la discusión.',
      duraciones: { min: 20, max: 34, ideal: 28 },
      cta: 'obligatorio',
      reglas: [
        'La objeción es de las REALES (las que salen en comentarios), no una de espantapájaros.',
        'La respuesta reconoce la parte razonable antes de refutar.',
        'La prueba es un dato o una cita, no una opinión.',
        'El giro interactivo invita a responder, no a debatir.'
      ],
      beats: [
        { id: 'comentario', rol: 'La objeción', frac: 0.10, energia: 0.8,
          on_screen: ['narrative/chat-play', 'text/quote-card'], broll: true,
          voz: '"No me funciona". Un comentario con mil likes.',
          on_text: 'NO ME FUNCIONA',
          reglas: ['Citá el comentario tal cual, entre comillas.', 'Reconocé que tiene sentido.'] },
        { id: 'respuesta', rol: 'La respuesta', frac: 0.26, energia: 0.7,
          on_screen: ['narrative/chat-play', 'emphasis/spotlight-dim'], broll: false,
          voz: 'Lo que falla no es la rutina: es esperar que se sostenga sola. Le faltan una hora fija y un mínimo.',
          on_text: 'LA RUTINA NO SE SOSTIENE SOLA',
          reglas: ['Refutá el mecanismo, no a la persona.', 'Primero lo razonable, después el ajuste.'] },
        { id: 'prueba', rol: 'La prueba', frac: 0.22, energia: 0.85,
          on_screen: ['data/stat-card', 'text/quote-card'], broll: true,
          voz: 'Con solo esas dos piezas, la adherencia subió del 31 al 68 en un mes.',
          on_text: '68%',
          reglas: ['Un dato con comparación clara.', 'La prueba responde DIRECTAMENTE la objeción.'] },
        { id: 'giro', rol: 'Giro interactivo', frac: 0.18, energia: 0.9,
          on_screen: ['narrative/quiz-chips', 'narrative/poll-chips'], broll: false,
          voz: '¿Qué te falta: la hora fija o el mínimo? Contestá el chip.',
          on_text: '¿QUÉ TE FALTA?',
          reglas: ['Pregunta binaria o de opciones cerradas.', 'Invitá a responder, no a discutir.'] },
        { id: 'cta', rol: 'CTA', frac: 0.24, energia: 0.75,
          on_screen: ['host/follow-cta', 'transition/color-slam'], broll: false,
          voz: 'El que contestó, ya sabe por dónde arrancar mañana. Seguila y arrancá vos también.',
          on_text: 'SEGUÍ LA CUENTA',
          reglas: ['Cerrá el loop del giro interactivo.', 'Máximo 3 oraciones.'] }
      ]
    },
    {
      id: 'concept-drop',
      nombre: 'Concepto único',
      resumen: 'Un solo concepto, definido con precisión, profundizado sin apuro y aplicado al día de hoy. Calma editorial, impacto conceptual.',
      duraciones: { min: 24, max: 40, ideal: 30 },
      cta: 'suave',
      reglas: [
        'UN concepto: si necesitás un segundo, no es este estilo.',
        'La definición cabe en una frase y usa palabras del día a día.',
        'El "por qué nadie te lo cuenta" tiene que doler: es el clímax.',
        'La aplicación es hoy, no "algún día".'
      ],
      beats: [
        { id: 'definicion', rol: 'Definición', frac: 0.09, energia: 0.6,
          on_screen: ['narrative/definition-card', 'text/keyword-pop'], broll: true,
          voz: 'Carga cognitiva: lo que procesa tu cabeza.',
          on_text: 'CARGA COGNITIVA',
          reglas: ['Definición en una frase, lenguaje llano.', 'La palabra del concepto va en pantalla.'] },
        { id: 'porque', rol: 'Por qué nadie te lo cuenta', frac: 0.29, energia: 0.8,
          on_screen: ['text/keyword-pop', 'emphasis/hand-circle'], broll: false,
          voz: 'La industria vende capacidad: más hábitos, más sistemas. Pero tu problema casi nunca es capacidad: es carga.',
          on_text: 'NO ES CAPACIDAD. ES CARGA.',
          reglas: ['El clímax conceptual del guion.', 'Contraste duro: lo que venden vs lo que pasa.'] },
        { id: 'aplicacion', rol: 'Aplicación de hoy', frac: 0.27, energia: 0.65,
          on_screen: ['text/typewriter', 'text/banner-tip'], broll: false,
          voz: 'Antes de sumar un hábito, restale una decisión. Elegí hoy a qué hora te sentás mañana.',
          on_text: 'RESTÁ UNA DECISIÓN',
          reglas: ['Aplicación específica para hoy.', 'Si es accionable en menos de 5 minutos, mejor.'] },
        { id: 'eco', rol: 'Eco final', frac: 0.19, energia: 0.5,
          on_screen: ['text/quote-card', 'transition/black-slam'], broll: false,
          voz: 'No necesitás más disciplina. Necesitás menos carga. Lo demás es ruido con buena tipografía.',
          on_text: 'MENOS CARGA',
          reglas: ['La frase que queda sonando.', 'Silencio después: el eco necesita aire.'] },
        { id: 'cta', rol: 'CTA suave', frac: 0.16, energia: 0.45,
          on_screen: ['host/follow-cta', 'transition/color-slam'], broll: false,
          voz: 'Si esto te dio calma y querés más, la cuenta está ahí.',
          on_text: 'SEGUÍ LA CUENTA',
          reglas: ['Invitación a la altura del estilo: baja voz.', 'Una oración.'] }
      ]
    }
  ];

  /* ------------------------------------------------------------------ *
   *  outline: style + duration -> beat windows snapped to the frame grid.
   *  Pure function.
   * ------------------------------------------------------------------ */
  function getStyle(idOrObj) {
    if (!idOrObj) return null;
    if (typeof idOrObj === 'object') return idOrObj;
    for (var i = 0; i < STYLES.length; i++) if (STYLES[i].id === idOrObj) return STYLES[i];
    return null;
  }

  function outline(opts) {
    var st = getStyle(opts.styleId || opts.estilo);
    if (!st) throw new Error('[guionstyles] estilo desconocido: ' + (opts.styleId || opts.estilo));
    var dur = opts.duracion || st.duraciones.ideal;
    dur = snap(Math.max(st.duraciones.min, Math.min(st.duraciones.max, dur)));

    var totalFrames = Math.round(dur / FRAME);
    /* distribute frames: round each fraction, hand the remainder (frame by
       frame) to the biggest beats in a stable order */
    var frames = st.beats.map(function (b) { return Math.round(b.frac * totalFrames); });
    var sum = frames.reduce(function (a, b) { return a + b; }, 0);
    var diff = totalFrames - sum;
    if (diff !== 0) {
      var order = st.beats.map(function (b, i) { return i; })
        .sort(function (a, b) {
          return (frames[b] - frames[a]) || (st.beats[a].frac - st.beats[b].frac);
        });
      for (var k = 0; k < Math.abs(diff); k++) {
        frames[order[k % order.length]] += diff > 0 ? 1 : -1;
      }
    }

    var theme = opts.tema || opts.temaGuion || '';
    var cuenta = opts.cuenta || null;
    var voice = cuenta ? (VOICES[cuenta] ? VOICES[cuenta].wpm : DEFAULT_WPM) : (opts.wpm || DEFAULT_WPM);

    var t = 0;
    var beats = st.beats.map(function (b, i) {
      var durB = frames[i] * FRAME;
      var beat = {
        id: b.id,
        rol: b.rol,
        energia: b.energia,
        tIn: snap(t),
        tOut: snap(t + durB),
        dur: snap(durB),
        frac: b.frac,
        on_screen: b.on_screen[0],
        on_screen_alt: b.on_screen.slice(1),
        broll: !!b.broll,
        reglas: b.reglas.slice(),
        voz: b.voz,
        on_text: b.on_text
      };
      if (b.stack) beat.stack = b.stack.slice();
      if (theme) beat.tema = theme;
      if (cuenta) beat.cuenta = cuenta;
      t += durB;
      return beat;
    });

    return {
      version: VERSION,
      estilo: st.id,
      estilo_nombre: st.nombre,
      cuenta: cuenta,
      voz_wpm: voice,
      tema: theme,
      duracion: snap(dur),
      frames: totalFrames,
      beats: beats
    };
  }

  /* ------------------------------------------------------------------ *
   *  validate: script -> checks. Every check is { id, label (es), ok,
   *  detail, beatId? }. The forja renders them; CI asserts on ids.
   * ------------------------------------------------------------------ */
  function validate(script, opts) {
    opts = opts || {};
    var st = getStyle(script.estilo);
    var checks = [];
    if (!st) {
      checks.push({ id: 'estilo', label: 'Estilo reconocido', ok: false, detail: 'estilo "' + script.estilo + '" no existe' });
      return { ok: false, checks: checks };
    }
    var beats = script.beats || [];
    var wpm = opts.wpm || script.voz_wpm || DEFAULT_WPM;
    var wps = wpm / 60;

    /* V1 cobertura temporal: [0, duracion] cubierto, sin huecos ni solapes */
    var dur = script.duracion || (beats.length ? beats[beats.length - 1].tOut : 0);
    var gapOK = true, gapDetail = '';
    var prev = 0;
    for (var i = 0; i < beats.length; i++) {
      var b = beats[i];
      if (Math.abs((b.tIn || 0) - prev) > FRAME / 2) {
        gapOK = false;
        gapDetail = 'hueco/solape antes de "' + (b.id || i) + '" (' + prev.toFixed(2) + 's → ' + (b.tIn || 0).toFixed(2) + 's)';
        break;
      }
      if (!(b.tOut > b.tIn)) { gapOK = false; gapDetail = 'beat "' + b.id + '" sin duración'; break; }
      prev = b.tOut;
    }
    if (gapOK && Math.abs(prev - dur) > FRAME / 2) {
      gapOK = false;
      gapDetail = 'los beats cierran en ' + prev.toFixed(2) + 's pero la duración es ' + dur.toFixed(2) + 's';
    }
    checks.push({ id: 'cobertura', label: 'Ventanas de beats cubren [0, duración] sin huecos', ok: gapOK, detail: gapDetail || beats.length + ' beats · ' + dur.toFixed(2) + 's' });

    /* V2 hook ≤ 3s + primera oración punchy */
    var hook = beats[0];
    if (hook) {
      var hookDur = hook.tOut - hook.tIn;
      checks.push({
        id: 'hook-ventana', label: 'El hook dura ≤ ' + HOOK_MAX.toFixed(1) + 's',
        ok: hookDur <= HOOK_MAX + FRAME / 2,
        detail: hookDur.toFixed(2) + 's'
      });
      var primera = sentences(hook.voz)[0] || '';
      var pw = countWords(primera);
      checks.push({
        id: 'hook-punch', label: 'Primera oración ≤ ' + HOOK_SENTENCE_MAX + ' palabras',
        ok: pw > 0 && pw <= HOOK_SENTENCE_MAX,
        detail: pw + ' palabras — "' + shortPhrase(primera, 8) + (countWords(primera) > 8 ? '…' : '') + '"'
      });
    }

    /* V3 duración en rango del estilo */
    var enRango = dur >= st.duraciones.min - FRAME && dur <= st.duraciones.max + FRAME;
    checks.push({ id: 'duracion', label: 'Duración ' + st.duraciones.min + '–' + st.duraciones.max + 's (ideal ' + st.duraciones.ideal + 's)', ok: enRango, detail: dur.toFixed(1) + 's' });

    /* V4 CTA presente si el estilo lo exige */
    if (st.cta === 'obligatorio') {
      var last = beats[beats.length - 1];
      var tieneCta = false;
      if (last) {
        var txt = (last.voz || '').toLowerCase();
        tieneCta = /segu[ií]|suscrib[ií]|contest[aá]|coment[aá]|guard[aá]|aplic[aá]|uni[íte]|arranc[aá]/.test(txt);
      }
      checks.push({ id: 'cta', label: 'CTA presente al final (el estilo lo exige)', ok: !!tieneCta, detail: last ? '"' + shortPhrase(last.voz, 6) + '…"' : 'sin beats' });
    }

    /* V5 on_screen válido contra el registry de cuelib */
    if (VALID_CARDS) {
      var malos = [];
      beats.forEach(function (b) {
        if (!b.on_screen) { malos.push((b.id || '?') + ': sin on_screen'); return; }
        if (!VALID_CARDS[b.on_screen]) malos.push((b.id || '?') + ': "' + b.on_screen + '"');
        (b.stack || []).forEach(function (sc) {
          if (sc && !VALID_CARDS[sc]) malos.push((b.id || '?') + ': stack "' + sc + '"');
        });
      });
      checks.push({ id: 'on-screen', label: 'Todos los on_screen existen en cuelib', ok: malos.length === 0, detail: malos.length ? malos.join(' · ') : 'OK' });
    } else {
      var sinCard = beats.filter(function (b) { return !b.on_screen; }).map(function (b) { return b.id; });
      checks.push({ id: 'on-screen', label: 'Cada beat declara on_screen', ok: sinCard.length === 0, detail: sinCard.length ? 'faltan: ' + sinCard.join(', ') : 'OK' });
    }

    /* V6 densidad de voz (ppm = palabras por minuto) por beat */
    var densos = [], muertos = [];
    beats.forEach(function (b) {
      var d = Math.max(b.tOut - b.tIn, 0.001);
      var ppmB = countWords(b.voz) / d * 60;
      if (ppmB > wpm * WPS_MAX) densos.push(b.id + ' (' + Math.round(ppmB) + ' ppm)');
      if (ppmB < wpm * WPS_MIN) muertos.push(b.id + ' (' + Math.round(ppmB) + ' ppm)');
    });
    checks.push({
      id: 'voz-densa', label: 'Voz no atropellada (≤ ' + Math.round(wpm * WPS_MAX) + ' ppm)',
      ok: densos.length === 0, detail: densos.join(' · ') || 'OK'
    });
    checks.push({
      id: 'voz-muerta', label: 'Voz sin aire muerto (≥ ' + Math.round(wpm * WPS_MIN) + ' ppm)',
      ok: muertos.length === 0, detail: muertos.join(' · ') || 'OK'
    });

    /* V7 oraciones legibles */
    var largas = [];
    beats.forEach(function (b) {
      sentences(b.voz).forEach(function (s) {
        if (countWords(s) > SENTENCE_MAX) largas.push(b.id + ': "' + shortPhrase(s, 6) + '…"');
      });
    });
    checks.push({ id: 'oraciones', label: 'Oraciones ≤ ' + SENTENCE_MAX + ' palabras', ok: largas.length === 0, detail: largas.join(' · ') || 'OK' });

    /* V8 higiene de texto: sin emojis, sin MAYÚSCULAS completas */
    var sucios = [];
    beats.forEach(function (b) {
      if (EMOJI_RE.test(b.voz || '')) sucios.push(b.id + ': emoji en la voz');
      var v = (b.voz || '').replace(/[^A-Za-zÁÉÍÓÚÑáéíóúñÜü]/g, '');
      if (v.length > 10 && v === v.toUpperCase()) sucios.push(b.id + ': toda en mayúsculas');
    });
    checks.push({ id: 'higiene', label: 'Sin emojis, sin mayúsculas totales', ok: sucios.length === 0, detail: sucios.join(' · ') || 'OK' });

    /* V9 broll donde el estilo lo pide */
    var sinBroll = [];
    beats.forEach(function (b, i) {
      var want = st.beats[i] && st.beats[i].broll;
      if (want && !(b.broll || (b.broll_cue && b.broll_cue.length))) sinBroll.push(b.id);
    });
    checks.push({ id: 'broll', label: 'Los beats que necesitan b-roll lo declaran', ok: sinBroll.length === 0, detail: sinBroll.length ? 'faltan: ' + sinBroll.join(', ') : 'OK' });

    return { ok: checks.every(function (c) { return c.ok; }), checks: checks, estilo: st.id, duracion: dur };
  }

  /* ------------------------------------------------------------------ *
   *  planCues: script -> cuelib cue plan. Deterministic; frame-snapped.
   *  Card internals (drawAt/popAt/…) live in the cards' own params.
   * ------------------------------------------------------------------ */
  function numberFrom(beat) {
    return extractNumber(beat.on_text || beat.voz || '');
  }

  /* per-card param builders; anything omitted falls back to cuelib defaults */
  var BUILDERS = {
    'bg/quiet-stage': function () { return {}; },
    'text/impact-open': function (b) { return { text: (b.on_text || shortPhrase(b.voz, 6)).toUpperCase() }; },
    'text/word-rise': function (b) { return { text: b.on_text || shortPhrase(b.voz, 8) }; },
    'text/keyword-pop': function (b) {
      var txt = b.on_text || b.voz;
      /* captions cortas: si nadie marcó la keyword, la última palabra la lleva */
      if (txt && txt.indexOf('*') === -1) txt = txt.replace(/(\S+)\s*$/, '*$1*');
      return { text: txt };
    },
    'text/typewriter': function (b) { return { text: b.on_text || b.voz }; },
    'text/quote-card': function (b) { return { quote: b.on_text || shortPhrase(b.voz, 12), author: b.autor || '' }; },
    'text/banner-tip': function (b) { return { body: b.on_text || shortPhrase(b.voz, 10), action: b.accion || '' }; },
    'emphasis/hand-circle': function (b) { return { text: b.on_text || shortPhrase(b.voz, 6) }; },
    'emphasis/strike-swap': function (b) {
      var parts = (b.on_text || '').split(/[→=]/);
      return { from: (parts[0] || 'MITO').trim().toUpperCase(), to: (parts[1] || b.on_text || 'VERDAD').trim().toUpperCase() };
    },
    'transition/color-slam': function (b) { return { word: (b.on_text || shortPhrase(b.voz, 3)).toUpperCase() }; },
    'transition/shape-wipe': function (b) { return { word: (b.on_text || '').toUpperCase() }; },
    'data/counter-roll': function (b) { var n = numberFrom(b); return n ? { value: n.value, suffix: n.suffix, label: b.label || '' } : {}; },
    'data/stat-card': function (b) { var n = numberFrom(b); return n ? { value: n.value, suffix: n.suffix, label: b.label || b.on_text || '' } : {}; },
    'data/unit-grid': function (b) {
      var n = numberFrom(b);
      if (!n) return {};
      var total = 100;
      var m = /de cada\s*(\d+)/i.exec((b.on_text || '') + ' ' + (b.voz || ''));
      if (m) total = parseInt(m[1], 10);
      var v = n.value;
      var cols = Math.max(2, Math.min(10, Math.ceil(Math.sqrt(total))));
      var rows = Math.ceil(total / cols);
      return { value: v, suffix: n.suffix, label: b.on_text || b.label || '', rows: rows, cols: cols };
    },
    'data/bar-rise': function (b) { var n = numberFrom(b); return n ? { label: b.label || b.on_text || '', percent: Math.max(0, Math.min(100, n.value)) } : {}; },
    'data/progress-ring': function (b) { var n = numberFrom(b); return n ? { value: n.value, suffix: n.suffix, label: b.on_text || b.label || '' } : {}; },
    'data/sparkline-metric': function (b) { return { label: b.on_text || b.label || '' }; },
    'data/step-line': function (b) {
      var pasos = (b.pasos || []).slice();
      if (!pasos.length) {
        var m = /^\s*\d+\.\s*(.+)$/.exec(b.on_text || '');
        if (m) pasos = [m[1]];
      }
      return pasos.length ? { steps: pasos, title: b.titulo || '' } : {};
    },
    'narrative/definition-card': function (b) {
      var word = (b.on_text || '').split(/[—:-]/)[0].trim() || shortPhrase(b.voz, 2);
      return { word: word.toUpperCase(), definition: b.definicion || b.voz, tag: b.tag || 'CONCEPTO' };
    },
    'narrative/duel-split': function (b) {
      var parts = (b.on_text || '').split(/\s+VS\s+|\s+vs\s+/);
      return { leftText: (parts[0] || 'MITO').toUpperCase(), rightText: (parts[1] || 'REALIDAD').toUpperCase(), winner: b.winner || 'right' };
    },
    'narrative/chat-play': function (b) {
      var msgs = b.mensajes;
      if (!msgs) {
        var q = /"([^"]+)"/.exec(b.voz || '');
        msgs = [{ from: 'them', text: q ? q[1] : shortPhrase(b.voz, 8) }];
      }
      return { messages: msgs };
    },
    'narrative/quiz-chips': function (b) {
      var opts = b.opciones || [];
      return opts.length ? { question: b.on_text || b.voz, options: opts, correct: b.correcta || 0 } : {};
    },
    'narrative/poll-chips': function (b) {
      var opts = b.opciones || [];
      return opts.length ? { question: b.on_text || b.voz, options: opts, pickIndex: b.elegida || 0 } : {};
    },
    'narrative/myth-switch': function (b) {
      var parts = (b.on_text || '').split(/[→=]/);
      return { myth: (parts[0] || 'MITO').trim().toUpperCase(), fact: (parts[1] || b.on_text || 'REALIDAD').trim().toUpperCase() };
    },
    'narrative/list-pop': function (b) { return b.items ? { items: b.items } : {}; },
    'host/follow-cta': function (b, script) {
      var cuenta = script.cuenta || b.cuenta || '';
      var handles = { mentalidad_feroz: '@mentalidad.feroz', estoico_diario: '@estoico.diario', riqueza_mental: '@riqueza.mental' };
      return { handle: b.handle || handles[cuenta] || '@cuenta', name: b.nombre || cuenta };
    },
    'host/corner-bubble': function (b) { return { name: b.nombre || '', role: b.rol_host || '' }; },
    'emphasis/spotlight-dim': function () { return {}; },
    'camera/slow-push': function () { return {}; },
    'transition/black-slam': function () { return {}; },
    'transition/theme-flip': function (b) { return { word: (b.on_text || '').toUpperCase() }; },
    'data/slider-stat': function (b) { var n = numberFrom(b); return n ? { value: n.value, label: b.on_text || '' } : {}; }
  };

  function planCues(script, opts) {
    opts = opts || {};
    var cues = [];
    var dur = script.duracion;

    /* background stage always present */
    cues.push({ cue: 'bg/quiet-stage', tIn: 0, tOut: dur, params: {} });

    (script.beats || []).forEach(function (b) {
      var card = b.on_screen;
      if (!card) return;
      if (opts.registry && !opts.registry[card]) return;
      var builder = BUILDERS[card];
      var params = builder ? builder(b, script) : {};
      /* explicit caller params win over derived ones */
      if (b.params) {
        Object.keys(b.params).forEach(function (k) { params[k] = b.params[k]; });
      }
      cues.push({ cue: card, tIn: snap(b.tIn), tOut: snap(b.tOut), params: params, beat: b.id });
      /* stack: cards simultáneas en la MISMA ventana (énfasis/cámara debajo
         de la principal; explicit b.params ya se aplicó a la principal) */
      (b.stack || []).forEach(function (sc) {
        if (!sc || sc === card) return;
        if (opts.registry && !opts.registry[sc]) return;
        var sb = BUILDERS[sc];
        cues.push({ cue: sc, tIn: snap(b.tIn), tOut: snap(b.tOut), params: sb ? sb(b, script) : {}, beat: b.id, stack: true });
      });
    });

    cues.sort(function (a, c) { return a.tIn - c.tIn || a.tOut - c.tOut; });
    return { version: VERSION, script: script.estilo || '', duracion: dur, cues: cues };
  }

  /* ------------------------------------------------------------------ *
   *  YAML export — deterministic string (fixed key order, frame-snapped
   *  numbers). Hand-rolled to keep byte-identical output across runs.
   * ------------------------------------------------------------------ */
  function yq(s) {
    s = String(s == null ? '' : s);
    if (s === '' || /[:#\-?*&!|>'"%@`{\[\]},]/.test(s) || /^\s|\s$/.test(s) || /\n/.test(s)) {
      return "'" + s.replace(/'/g, "''") + "'";
    }
    return s;
  }

  function toYaml(script) {
    var L = [];
    L.push('# guion — generado por guionstyles v' + VERSION);
    L.push('estilo: ' + script.estilo);
    if (script.cuenta) L.push('cuenta: ' + script.cuenta);
    L.push('duracion: ' + script.duracion);
    L.push('voz_wpm: ' + script.voz_wpm);
    if (script.tema) L.push('tema: ' + yq(script.tema));
    L.push('beats:');
    (script.beats || []).forEach(function (b) {
      L.push('  - id: ' + b.id);
      L.push('    rol: ' + yq(b.rol || ''));
      L.push('    t_in: ' + b.tIn);
      L.push('    t_out: ' + b.tOut);
      L.push('    on_screen: ' + (b.on_screen || ''));
      if (b.stack && b.stack.length) L.push('    stack: [' + b.stack.map(yq).join(', ') + ']');
      if (b.on_text != null && b.on_text !== '') L.push('    on_text: ' + yq(b.on_text));
      L.push('    voz: ' + yq(b.voz || ''));
      if (b.broll || b.broll_cue) L.push('    broll_cue: ' + yq(b.broll_cue || 'a definir'));
      if (b.params) {
        L.push('    params:');
        Object.keys(b.params).sort().forEach(function (k) {
          var v = b.params[k];
          L.push('      ' + k + ': ' + (typeof v === 'number' ? v : yq(JSON.stringify(v))));
        });
      }
    });
    return L.join('\n') + '\n';
  }

  function loadRegistry(cards) {
    /* cards: cuelib registry.json ({cards:[...]}) or an {id: def} map */
    var map = {};
    if (Array.isArray(cards)) {
      cards.forEach(function (c) { map[c.id] = c; });
    } else if (cards) {
      map = cards;
    }
    VALID_CARDS = map;
    return map;
  }

  var GuionStyles = {
    version: VERSION,
    FPS: FPS,
    FRAME: FRAME,
    VOICES: VOICES,
    DEFAULT_WPM: DEFAULT_WPM,
    styles: STYLES,
    style: getStyle,
    outline: outline,
    validate: validate,
    planCues: planCues,
    toYaml: toYaml,
    loadRegistry: loadRegistry,
    util: {
      countWords: countWords,
      sentences: sentences,
      extractNumber: extractNumber,
      shortPhrase: shortPhrase,
      snap: snap
    }
  };

  /* browser + node */
  if (typeof module !== 'undefined' && module.exports) module.exports = GuionStyles;
  root.GuionStyles = GuionStyles;
})(typeof window !== 'undefined' ? window : globalThis);
