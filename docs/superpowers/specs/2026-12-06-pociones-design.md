# Pociones de Nova 3 — diseño

## Por qué
El dueño quiere en Nova 3 las pociones de Miscelánea (las cuatro tandas: del cuerpo, de la voz, cupido/enemigo y
rarezas) **y** pociones nuevas (movimiento, voz, rol/escondite, pantalla). Como con el móvil: no se portan, se
**rehacen y mejoran** (Forge → Fabric 1.20.1, mojmap). Miscelánea está en `/home/claude/hcuadrado428/miscelanio_nova`
(`pociones/`, `registry/ModPotions`, `effect/`, `voz/`, `tortura/efectos/`, `bromas/`, `estatica/`, `sedante/`):
mírala antes de cada efecto para saber qué hacía y qué fallaba.

Respuestas del dueño:
- Todas las tandas de Miscelánea, más todas las nuevas propuestas.
- «Algunas, con receta»: las suaves se fabrican en supervivencia; las fuertes, solo para admins.
- Simple Voice Chat: «la que tú quieras» → se compila contra la **API de SVC** (`de.maxhenkel.voicechat:voicechat-api`,
  repo `https://maven.maxhenkel.de/repository/public`) y se recomienda la última de 1.20.1 (2.6.x). SVC es
  **opcional**: sin él, el mod funciona y las pociones de voz solo cambian el chat.

## Tandas (un PR cada una)
1. **Pociones 1 — base, cuerpo, amor y movimiento** (este encargo):
   - base común: registro de efectos y pociones (normal, larga, fuerte cuando tenga sentido, arrojadiza y persistente
     las de vanilla), recetas del soporte, sincronización de estado al cliente, configuración y comando de admin;
   - del cuerpo: **gigante, enano, espejismo, ecolocalización, sed de sangre, niebla viviente**;
   - **cupido y enemigo**;
   - nuevas de movimiento: **rebote, luna, pies de hielo, burbuja**.
2. **Pociones 2 — voz** (junto con la integración de SVC que usarán las llamadas): helio, tartamudeo, ventilador,
   borrachera + robot, eco, ardilla, risa.
3. **Pociones 3 — rarezas, rol y pantalla**: fantasma, miedo, estática, sedante, mareo, controles cambiados (arrojadiza)
   + camaleón, huellas, imán + sepia, visión térmica, ciego al color.

## Qué hace cada una (tanda 1)
- **Gigante / enano**: caja de colisión, altura de ojos, cámara, alcance, paso y salto a escala (gigante ×2, enano ×0,5;
  fuerte ×3 / ×0,33). Gigante: empujón ×3 y pisotón al caer de altura (daño en área pequeño, sin romper bloques);
  enano: recibe ×1,5 de daño y cabe por huecos de 1 bloque. 1.20.1 no tiene atributo de escala: se hace con mixins
  (`getDimensions`/`refreshDimensions`, altura de ojos, render con `PoseStack.scale`), **sin Pehkui**. Al acabar el
  efecto, si no cabe (techo bajo), se le empuja a un sitio libre o se alarga el efecto hasta que quepa: nunca asfixiarse
  en un bloque. Debe verse bien para los demás (modelo, nombre, sombra) y en primera persona.
- **Espejismo**: los demás te ven como otro jugador conectado al azar (piel, nombre en la etiqueta y en el tab no; solo
  el modelo y la etiqueta encima de la cabeza). No funciona con admins en vanish como disfraz ni como objetivo.
- **Ecolocalización**: pantalla casi negra; ves en ondas los sonidos cercanos (pasos, bloques, mobs) y, al agacharte,
  das una palmada que ilumina en onda lo que hay alrededor. Visión nocturna de vanilla no lo anula.
- **Sed de sangre**: a puño limpio, golpes muy fuertes y empujón enorme; con algo en la mano no pega. Mina ×1,5. Si mata,
  la víctima revienta en partículas (sin gore gráfico). Contra jugadores, daño con tope configurable.
- **Niebla viviente**: los mobs no te fijan como objetivo a más de 3 bloques; partículas de niebla a tu alrededor.
- **Cupido**: dos entidades con cupido a ≤32 bloques se atraen hasta juntarse; corazones. **Enemigo**: dos con enemigo
  se hacen daño al acercarse, más cuanto más cerca.
- **Rebote**: al caer rebotas como en slime (sin daño de caída); agachado no rebotas.
- **Luna**: poca gravedad (saltos altos y caída lenta), sin daño de caída suave.
- **Pies de hielo**: como Paso helado de vanilla pero también sobre lava no (solo agua) y deja escarcha que se derrite.
- **Burbuja**: flotas dentro de una pompa visible que sube despacio; un golpe la revienta y caes sin daño.

## Recetas (decisión mía, el dueño dijo «algunas»)
- **Con receta** (soporte de pociones): gigante, enano, ecolocalización, niebla viviente, cupido, enemigo, rebote, luna,
  pies de hielo, burbuja. Redstone alarga, piedra luminosa potencia (cuando haya fuerte), pólvora y aliento de dragón
  como en vanilla. Ingredientes elegidos para que no choquen con vanilla ni entre sí; tabla en el README.
- **Solo admins** (creativo de op y panel/comando, nunca en el creativo con límite de un rango): espejismo, sed de sangre.
- Que ninguna «solo admins» se pueda sacar de cofres, aldeanos, brujas ni del creativo de rango.

## Normas
- Todo lo que cambia el juego lo decide el servidor; el cliente solo dibuja. Estado al cliente solo de entidades
  cercanas y cuando cambia.
- Contra jugadores: topes configurables (`Config.SERVIDOR`, `pociones.*`) y un interruptor por poción
  (`pociones.<id>.activa`).
- Vanish: un admin en vanish no se ve afectado por cupido/enemigo de otros ni es objetivo de espejismo.
- Leche quita todo, como vanilla. Morir quita todo y deja el tamaño normal.
- Iconos de efecto y colores propios (texturas del mod, nada de copyright). Idiomas en es_es y en_us.
- Paquete `com.nova3.pociones` (cliente en `com.nova3.client.pociones`).

## Fracaso
- Que alguien se quede atascado en un bloque o se asfixie al cambiar de tamaño.
- Que una poción de admin se pueda conseguir en supervivencia.
- Que un cliente trucado se aplique un efecto o cambie su tamaño.
- Que cupido/enemigo/sed de sangre sirvan para matar sin tope a otro jugador.
