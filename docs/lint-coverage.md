# Lint y cobertura: investigación previa y veredicto (audit lote 2, ítem 4)

Fecha: 2026-12-13. Alcance: elegir herramienta(s) de lint/formato/
análisis y cobertura para un repo de 50.132 líneas Kotlin, 15 módulos
(6 de producto multiplatform con subconjuntos JVM/Android/JS/Wasm,
el resto JVM), Gradle 9.6.1, AGP 9.2.1, Kotlin 2.4.0 (catálogo
externo `rootLibs` 1.2.7, verificado descargándolo de Maven Central:
no contiene detekt, ktlint, Spotless ni Kover — las versiones van en
catálogos locales, el externo no se toca), configuration-cache en
`problems=fail` (ítem 2 de este lote), y verificación solo vía CI
(este entorno no corre Gradle localmente).

## Candidatos evaluados

### detekt (análisis estático)
- **Qué cubre:** smells, complejidad (ciclotomática/cognitiva,
  LongMethod/LongClass…), potential-bugs, estilo, documentación,
  excepción segura, performance. Es el único maduro Kotlin-nativo en
  complejidad/smells. No formatea (su módulo `formatting` 1.x envolvía
  ktlint).
- **KMP/source sets:** el plugin Gradle 1.23 crea tareas por
  compilación para KMP/Android (full analysis con classpath en
  JVM/Android; light en JS/Wasm); 2.0 registra tareas por compilación
  y por source set.
- **Baseline:** sí, `detektBaseline` genera XML por módulo; nacer
  verde = baseline commiteado + gate posterior.
- **Gradle/CC:** 1.23.8 (última estable, 2025-02-20, built against
  Kotlin 2.0.21) usa la API deprecada `ReportingExtension.file()`
  (detekt#8452) y tiene issues abiertos con Gradle 9/AGP 9
  (BaseExtension, detekt#8532). Con `problems=fail` eso es un riesgo
  concreto que el CI de generación debe dirimir. 2.0.0-alpha.8
  (built/tested contra Kotlin 2.4, Gradle 9.9, AGP 9.5) calza con
  nuestro stack pero es alpha: IDs nuevos (`dev.detekt`), config más
  estricta, baselines incompatibles entre majors.
- **Velocidad:** análisis ligero por defecto; full (type resolution)
  en JVM/Android suma minutos sobre ~50k LOC en CI. Medido en la
  corrida de generación de este ítem.
- **Mantenimiento:** estable 1.23 en modo mantenimiento desde 2025;
  2.0 en alphas durante 2026 con migración activa. Riesgo medio.

### ktlint (formato + estilo) vía plugin Gradle `org.jlleitschuh.gradle.ktlint`
- **Qué cubre:** formato y reglas de estilo del engine ktlint
  (pinterest/ktlint). Sin complejidad ni smells profundos.
- **KMP/source sets:** recorre los directorios Kotlin de todos los
  source sets (jvm/android/js/wasmJs); sin type resolution.
- **Baseline:** sí, `ktlintGenerateBaseline` por módulo
  (`ktlint-baseline.xml`); nacer verde sin reescribir el repo.
- **Gradle/CC:** plugin 15.0.1 (2026-12-10), mantenido activamente;
  compatible con Gradle 9 y configuration cache.
- **Velocidad:** la más rápida de las opciones (segundos).
- **Mantenimiento:** alto (releases mensuales en 2025-2026).

### Spotless (orquestador de formato)
- **Qué cubre:** delega en engines: ktlint o ktfmt para Kotlin.
  No aporta análisis propio (su step `detekt` histórico quedó
  depreciado/limitado a formatting).
- **KMP/CC:** 8.10.x (2026), CC-compatible declarado.
- **Baseline:** no tiene baseline propio para ktlint; nacer verde
  exige o formatear todo el repo (reescritura masiva, fuera de
  alcance) o confiar en el baseline de ktlint por debajo.
- **Costo:** abstracción extra (targets, ratios, provisioning de
  engines) para ganar solo lo que el plugin ktlint ya da directo.

### Otros considerados y descartados
- **ktfmt** (formateador Google): solo formato, estilo opinionado
  distinto al oficial de ktlint; vía Spotless suma lo mismo que
  Spotless sin baseline propio.
- **Semgrep / SonarQube:** reglas potentes pero sin plugin Gradle
  nativo maduro para este stack (CLI/server externos, más superficie
  operativa que el problema pide hoy).
- **PMD:** soporte Kotlin experimental/limitado; Java-first.
- **Android Lint:** ya corre en módulos Android vía AGP; no cubre
  JVM/JS/Wasm ni reemplaza análisis Kotlin general.
- **`explicitApi()` + dumps `.api`** (binary-compatibility-validator):
  no es lint de smells; exigirlo hoy obliga a anotar miles de
  tipos de retorno públicos. Se deja como futuro separado, no parte
  de este ítem.

## Cobertura: Kover vs JaCoCo
- **Kover 0.9.11** (plugin portal, 2026-09-29, Kotlin Team):
  CC-compatible ✓, soporte AGP (incl. 9.x), granularidad por
  source set, `koverVerify` con `minBound`. Solo mide targets
  JVM/Android (JS/Wasm quedan fuera por diseño de la plataforma).
  Evitar `kover` merging-config: rompe CC/aislamiento; se aplica
  por módulo vía convención.
- **JaCoCo:**-plugin Gradle clásico, sin soporte KMP real
  (source sets common/js ignorados igual, pero su integración
  KMP/Android es manual y frágil frente a Kover nativo).
Veredicto cobertura: **Kover**, por módulo, umbral suave = piso
medido en CI menos un margen (nunca aspiracional).

## Veredicto

**Dos herramientas, cada una en su carril, aplicadas desde
`build-logic` (convenciones del ítem 3):**

1. **ktlint** (`org.jlleitschuh.gradle.ktlint` 15.0.1) para formato
   y estilo. Baseline por módulo generado en CI.
2. **detekt** para análisis (complejidad, smells, potential-bugs,
   estilo semántico). Se intenta primero la estable **1.23.8**; si
   el CI de generación confirma la incompatibilidad Gradle 9/CC
   anticipada por la evidencia, se pasa a **2.0.0-alpha.8**
   (`dev.detekt`) aceptando el riesgo alpha documentado, porque la
   alternativa (1.23.8 roto) no es una opción. Baseline por módulo
   generado en CI; config compartida en `config/detekt/detekt.yml`.
3. **Kover 0.9.11** vía convención `videostudio.coverage`, con
   `koverVerify` por módulo y umbrales medidos.

**Costo de mantener dos herramientas de lint:** dos versiones que
seguir (ktlint-gradle y detekt) y dos baselines que regenerar ante
majors. Se acepta porque los carriles no se solapan (ktlint no
mide complejidad/smells; detekt ya no formatea en 2.0 y en 1.23 su
formatting es un wrapper ktlint deprecado): combinarlos vía
Spotless ocultaría el mismo costo detrás de una capa extra sin
baseline propio. Si detekt 2.0 estable incorpora el wrapper ktlint
de forma soportada, esta decisión se revisa.

**Gate:** ambas corren dentro de `check` (los plugins cablean sus
tareas ahí), así que el `build` de CI ya es el gate; `koverVerify`
se suma como paso explícito en el job de Ubuntu. Configuration
cache sigue en `problems=fail`: cualquier incompatibilidad de los
plugins con CC rompe el build y se trata como bloqueante del ítem,
no como warning aceptado.

## Medición y aplicación (2026-12-13)

Generación en CI (workflow temporal, ya retirado; artefactos
descargados y commiteados): config default de detekt, baselines
ktlint por módulo (14/14), baselines detekt por módulo — fusión por
unión de IDs de las tareas light, full (Main/Test) y por
compilación KMP —, y reportes Kover XML de los 12 módulos con
targets JVM/Android.

Limitación encontrada (evidencia CI): en detekt 1.23.8 la tarea
agregada `detekt` es NO-SOURCE en los 6 módulos KMP (el análisis
vive en las tareas por compilación — EXPERIMENTAL en JVM/Android
y las de metadata (`detektMetadataCommonMain` es la que analiza
el código común KMP) — que el plugin no cablea a `check`; y
`render:cards` solo analiza vía metadataCommonMain (sus tareas
Jvm/Android/Js son NO-SOURCE, limitación del plugin con el target
android-kotlin-multiplatform-library + Compose). ktlint sí cubre
todas las fuentes en todos los módulos. Mitigación aplicada: la
convención `videostudio.lint` cablea explícitamente todas las
tareas de análisis detekt (incluidas las metadata) a `check`, con
baselines generados por esas mismas tareas y fusionados por unión
de IDs por módulo (más los archivos por compilación
`baseline-main/test.xml` donde el plugin los usa). Se revisa al
pasar a detekt 2.x, donde las tareas por source
set/compilación son de primera clase.

Cobertura LINE medida (Kover, CI) y bound soft aplicado
(medido menos 2 puntos, piso 0):

| Módulo | Medido | Bound |
|---|---|---|
| core/data | 96.4% | 94 |
| core/accounts | 95.2% | 93 |
| core/engine | 93.2% | 91 |
| tui | 90.2% | 88 |
| core/domain | 89.6% | 87 |
| studio/server | 81.6% | 79 |
| remote | 67.8% | 65 |
| desktopApp | 64.7% | 62 |
| shared | 43.0% | 41 |
| androidApp | 28.5% | 26 |
| cli | 21.7% | 19 |
| render/cards | 7.5% | 5 |

Medido en CI Linux desde el artefacto `kover-reports`
(`koverXmlReport` tras `koverVerify`): `core:domain` y `core:data`
dejaron el 0 cuando recibieron suites JVM propias en diciembre de
2026 (modelos puros y workspace/config), y sus cotas ya no son
decorativas. `studio:web` y `webApp` (JS/Wasm) no llevan Kover por
diseño de plataforma.
