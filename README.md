# Nova 3

**El mod del servidor, para Fabric y Minecraft 1.20.1.** Nace de Miscelánea, pero no lo copia entero: se va
haciendo poco a poco, con lo que de verdad se usa, herramientas para admins y cosas nuevas.

| | |
|---|---|
| **Minecraft** | Java 1.20.1 |
| **Cargador** | Fabric Loader 0.20.1 o más |
| **Lado** | Cliente **y** servidor (los dos necesitan el mod) |
| **Idiomas** | Español e inglés |

## Instalación

1. Instala **Minecraft Java 1.20.1** con **Fabric Loader**.
2. Pon en la carpeta `mods` el `.jar` de Nova 3 y **Fabric API** (para 1.20.1).
3. En un servidor, el mod y Fabric API van **en el servidor y en todos los clientes**, en la misma versión.

## Peluches del staff

Siete peluches, uno por persona: **Doug, Nikki, Aaron, Nova, Yayi, Cloud y Kyo**. Están en la pestaña **Nova 3** del
creativo (no tienen receta) y al romperlos se recuperan.

| Qué haces | Qué pasa |
|---|---|
| Colocarlo | Mira hacia ti, en 16 direcciones |
| Clic derecho en el bloque | Chilla, cada uno con su tono. Si abusas se cansa y le baja el tono; descansa solo |
| Agachado + clic derecho en el bloque | Lo abrazas: un corazón, algo de regeneración y el peluche descansa |
| Clic derecho con él en la mano, mirando al aire | Lo lanzas: rebota, chilla, no hace daño y se queda en el suelo |
| Agachado + clic derecho con él en la mano, mirando al aire | Te lo pones de gorro |
| Llevarlo encima (inventario, cabeza o mano secundaria) | Los fantasmas te dejan en paz |

## El móvil

Un smartphone dentro del juego. Se fabrica con 6 lingotes de cobre, un panel de cristal, redstone y un fragmento de
amatista, y la carcasa se tiñe poniéndolo con un tinte en la mesa de crafteo.

- **Abrirlo:** clic derecho con él en la mano, o su tecla (**B** por defecto) si lo llevas en el inventario.
- **Moverse:** clic derecho o Escape vuelve atrás; la barra de abajo vuelve al inicio.

| App | Qué hace |
|---|---|
| **Reloj** | La hora del juego y una alarma. Suena de verdad (la oye quien esté cerca) y solo si llevas el móvil |
| **Linterna** | Alumbra el mundo donde miras, y lo ve todo el mundo. Se apaga si te quedas sin móvil, mueres o sales |
| **Ajustes** | Fondo de pantalla |
| **Agenda** | Sale sola: todo el que lleva un móvil en el inventario, conectado o no. Tocar a alguien abre su chat |
| **Teléfono** | Llamadas y videollamadas a tu agenda o a un grupo de chat, con historial (mira «Llamadas y videollamadas») |
| **Chats** | Mensajes entre dos y grupos (crearlos, salirse y, quien lo creó, añadir y quitar gente). Avisa con sonido, un cartel y el número de sin leer en el icono |
| **Banco** | Tu saldo, tus movimientos y Bizum a cualquiera de tu agenda (mira «Banco, Bizum y cajero») |
| **Cámara** | Fotos y vídeos cortos del mundo con filtros, zoom y selfie (mira «Cámara y galería») |
| **Fotos** | Tus fotos y vídeos: verlos, borrarlos y mandarlos a un chat |
| **Minegram** | La red social del servidor: publicar fotos con pie, me gusta, comentarios, perfiles, seguir, buscar y avisos (mira «Minegram») |
| **Mapa** | Lo que has explorado, tus puntos guardados, compartir tu ubicación y un GPS (mira «Mapa y GPS») |
| **Ayuda** | Escribir a los admins: reportar a un jugador, un fallo, una pregunta u otra cosa, con una foto tuya si quieres; y tus reportes con su respuesta (mira «Panel de admins → Reportes») |

La alarma, el fondo y el historial de llamadas se guardan en el servidor (`data/nova3_movil.dat`, dentro del mundo).

Los chats y la agenda se guardan también en el servidor, en su propio archivo (`data/nova3_chats.dat`). Quien no lleva
móvil no sale en la agenda; quien sale del servidor con el móvil encima sigue saliendo como «desconectado» y se le
pueden dejar mensajes. Si la otra persona de un chat se queda sin móvil, el chat se pone en gris y no se le puede
escribir hasta que lo recupere. Si alguno de estos archivos no se pudiera leer al arrancar, se guarda una copia al lado
(`.roto-<fecha>`) antes de empezar de cero.

## Cámara y galería

- **El visor no copia nada**: con la Cámara abierta, la pantalla del móvil tiene un hueco por el que se ve el mundo tal
  como lo dibuja tu juego (sin HUD ni mano). Se usa como una mira: el ratón mueve la cabeza, **clic izquierdo** (o
  Espacio) dispara, la **rueda** hace zoom, **A/D** cambia el filtro, **R** el selfie, **G** abre la galería y
  **clic derecho** o Escape sale. Con **Alt** pulsado el puntero se suelta para tocar los botones de la pantalla.
- **Selfie**: la cámara sale del móvil que sujetas, a un brazo de la cara, mirándote (no atraviesa bloques: si no cabe,
  se acerca). **P** alterna **mano** y **palo selfie** (más lejos y más alto, de cuerpo entero) y la **rueda** acerca
  o aleja el móvil. Se te ve con el brazo levantado y el móvil en la mano; el servidor se lo cuenta a quien está cerca
  (48 bloques, a los 24 más cercanos, como mucho 4 avisos por segundo) para que también lo vean.
- **Palo selfie** (objeto, en la pestaña Nova 3): se fabrica con una pepita de hierro arriba, dos palos debajo en
  columna y un hilo al lado del de abajo. Para el modo palo hay que **llevarlo encima** (inventario o mano secundaria,
  como el móvil); sin él la ayuda lo dice, **P** avisa de que hace falta y la rueda no pasa de la distancia de la mano.
  Si lo sueltas con el palo puesto, vuelves a la mano. Con el palo, te sale en la mano levantada, extendido hasta el
  móvil, que va sujeto en la punta mirándote: en tu visor (y en la foto) entra por abajo hasta tu mano, y lo largo que
  está depende de la rueda. Los demás te ven con el palo y tu móvil en la punta (a ellos les sale siempre del largo
  normal). El servidor no reparte la pose del palo de quien no lo lleva: la cambia por la de la mano.
- **La foto** se hace como F2: es la imagen final de un fotograma en el que no se dibujan ni el móvil ni el HUD, y en
  el que el mundo lleva el zoom justo para que el encuadre del visor ocupe toda la altura de la ventana (se mantiene
  unos fotogramas bajo el destello antes de leerla). Sale en 3:4, a la resolución de tu pantalla (hasta 1280 px), con el
  filtro elegido, en JPEG. Con Iris (shaders) no hay ese zoom: se recorta el visor a la resolución que tiene en pantalla.
- **Vídeos cortos**: **V** (o tocar «Foto · Vídeo» encima del filtro con Alt) pasa la cámara a vídeo; el disparador
  se pone rojo. Un clic empieza a grabar y otro para; si se **mantiene** el clic, para al soltarlo. Arriba del visor
  salen un punto rojo y el tiempo (hasta **15 s**, configurable). Graba lo que ves por el visor (normal o selfie, con
  mano o palo, con zoom y con el filtro elegido), sin HUD ni móvil y **sin sonido**. Se toma una imagen cada 0,1 s
  de reloj, cada una con su marca de tiempo: si el juego va a menos FPS, la anterior dura más, así que el vídeo dura
  siempre lo que duró de verdad (ni a cámara rápida ni lenta). Sale en 3:4, del tamaño del visor en tu pantalla y como
  mucho 360×480. Copiar la imagen se hace en la tarjeta gráfica y se lee sin esperarla; comprimir, en otro hilo.
  Si el juego se queda parado más de 3 s mientras grabas, el hueco se rellena con la imagen de antes: no se pierde el
  vídeo. Lo que se graba se comprueba con las reglas del servidor antes de subirlo.
- **Galería** (app Fotos): cuadrícula (los vídeos, con ▶ y lo que duran), verla en grande, borrar (con confirmación) y
  mandar a un chat. En los chats, la foto o el vídeo sale en la burbuja y se abre al tocarla. Un vídeo se ve con
  **play/pausa** (o tocando la imagen) y una **barra de tiempo** que se puede tocar para saltar; en Minegram, al abrir
  la publicación, se ve **en bucle**.
- **Quién ve qué**: su dueño y quien esté ahora en un chat donde se mandó. A cualquier otro el servidor le contesta lo
  mismo que si la foto no existiera.
- **Para admins**: cada foto es un archivo, `nova3/fotos/<id>.jpg` (y su miniatura `<id>.min.jpg`; un vídeo,
  `<id>.vid` con su índice de tiempos y sus fotogramas JPEG, y la misma miniatura), dentro del mundo;
  el índice (de quién es cada una y a qué chats se mandó) está en `data/nova3_fotos.dat`, se escribe en el disco unos
  segundos después de cada cambio (fuera del hilo del servidor) y tiene su copia `.bien` como los demás. Borrar una
  foto borra sus archivos. Lo que llega se guarda vuelto a comprimir (sin datos pegados). Al arrancar se borran los
  archivos sueltos de la carpeta (solo si el índice se lee bien) y, si se configura, las fotos de quien lleva muchos
  días sin entrar. Para el panel: `Fotos.borrarTodasDe`. El servidor comprueba cada foto
  que llega (que es un JPEG de verdad, sus medidas y su tamaño) y limita las subidas (a medias, por segundo y
  abandonadas). En el registro sale `[Fotos]` con cada foto guardada. El código deja la puerta para que el panel
  pueda verlas más adelante (`Fotos.verTambien`).
  Los vídeos tienen sus opciones: `movil.videos.por_jugador` (30, aparte de las fotos; 0 = no se graban),
  `movil.videos.max_kb` (4096) y `movil.videos.max_segundos` (15), y cuentan en `movil.fotos.max_total_mb`. El servidor
  comprueba cada vídeo fuera de su hilo (cabecera, índice de tiempos —que empiecen en 0, avancen y no pasen de 12 por
  segundo—, medidas de cada fotograma por su cabecera antes de descomprimirlo, tamaños) y vuelve a comprimir cada
  fotograma; prepara uno a la vez y hasta 5 esperan su turno (no se rechazan), cada jugador tiene como mucho uno
  subiéndose o preparándose y empieza uno cada 3 s, y cada vídeo tiene un tope de compresiones y de 20 s de trabajo
  (si se pasa, se rechaza: «Vídeo demasiado pesado»). Los topes del jugador, el disco y el sitio en la cola se miran
  **al empezar** a subir, antes de recibir nada. Entre todas las subidas, lo que está a medias en la memoria del servidor
  no pasa de `movil.subidas.max_mb_a_medias` (64). Si un vídeo no se puede mandar (demasiados en camino, o su archivo
  no se lee), el móvil enseña «No se puede ver el vídeo ahora». En el registro sale `[Vídeos]`.
- **Para programadores**: lo grande viaja por trozos con `Subidas` / `SubidasCliente` (del cliente al servidor) y
  `Bajadas` / `BajadasCliente` (al revés), en `movil/red`. Cualquier app puede usarlo igual (Minegram lo usa para sus fotos).
  Lo grande que está en el disco (un vídeo) sale con `Bajadas.mandarArchivo`: se lee de trozo en trozo en un hilo propio,
  sin cargarlo entero (3 archivos en cola por jugador, 48 entre todos, 64 MB cada uno como mucho). Lo de cada jugador sale
  por turnos (una miniatura no espera detrás de un vídeo) y, si se da con qué, cada 8 trozos se vuelve a mirar si aún
  puede recibirlo (si no, se corta y se avisa).

## Llamadas y videollamadas

La app **Teléfono** tiene dos pestañas: **Recientes** (perdidas en rojo, hechas y recibidas, con lo que duraron; tocar
una devuelve la llamada igual que fue) y **Contactos** (tu agenda, con un botón de llamar y otro de videollamada). En
la cabecera de un chat (entre dos o de grupo) también hay un teléfono.

- **Te llaman**: suena el tono (solo lo oyes tú) y, con el móvil guardado, sale un cartel arriba: **K** la coge y
  **Mayús+K** la rechaza, sin abrir el móvil (la tecla se cambia en Controles → Nova 3; es la K para no chocar con la N
  de Simple Voice Chat). Con el móvil abierto sale la pantalla de la llamada. A los 30 segundos sin cogerla queda como
  **perdida**: en el historial (con un número sobre el icono hasta que lo miras) y, si es entre dos y ya teníais chat,
  en vuestro chat. Si estás en otra, a quien llama le sale **Ocupado** (y a ti solo te queda una perdida suya, aunque
  insista).
- **Hablando**: con el móvil guardado, una pastilla arriba con quién y cuánto lleva (**K** cuelga). En la pantalla:
  silenciar el micro, poner la cámara y colgar. Morir no corta la llamada; salir del servidor o quedarte sin móvil, sí.
- **La voz va por Simple Voice Chat** (mod aparte, en el servidor y en los clientes; recomendada la última para 1.20.1):
  lo que dices le llega a los de la llamada **a cualquier distancia y en cualquier dimensión**, sin posición, además de
  oírte como siempre quien esté cerca. Si estáis al lado no se os oye doble. **Sin Simple Voice Chat el mod funciona
  igual**, pero la llamada no lleva sonido (solo vídeo): la pantalla lo avisa, y también si alguien de la llamada no
  tiene el chat de voz puesto.
- **Videollamada**: con la **cámara de delante** (la que sale al encender la cámara) al otro se le dibuja en tu móvil
  con su piel, de cara y con lo que lleva en la cabeza, moviendo la cabeza como la mueve él y con el color de su cielo
  detrás: nítido y sin tirones, porque por la red solo va hacia dónde mira y si habla. Con la **de atrás** se ve lo que
  ve él, como un vídeo de verdad (unas 8 imágenes por segundo, de 160×213 a 240×320 según lo que dé el servidor); si se
  pierde una imagen se queda la anterior, nunca en negro. Tu imagen sale pequeña arriba a la derecha (con la de atrás,
  es un hueco por el que ves el mundo, sin HUD ni mano). Botones: micro, cámara, colgar, cambiar de cámara y pantalla
  completa (tocar la pantalla devuelve los botones).
- **De grupo**: desde un chat de grupo, suena a los que estén conectados, con móvil y libres, hasta 6 contándote a ti.
  Se oyen todos; en vídeo, en mosaico. Si alguien cuelga, los demás siguen. Quien sale del grupo (o al que quitan) sale
  al momento de la llamada. Si sois muchos con la cámara de atrás, el vídeo baja de imágenes por segundo y luego de
  tamaño antes que dejar de verse; si aun así no llega imagen, sale «Sin imagen».
- **Contra el spam**: después de colgar o rechazar, quien llamó espera 5 segundos para volver a llamar a esa persona (o
  grupo), el doble con cada una seguida que no se coge (hasta 2 minutos); cada uno puede intentar como mucho
  `movil.llamadas.por_minuto` llamadas por minuto (6); y en un chat no se escribe más de una «Llamada perdida» por minuto.
  A quien lo intenta antes le sale «Espera un poco».
- **Vanish y moderación**: a un admin en vanish no se le puede llamar (sale «No disponible», igual que a un
  desconectado) salvo que tenga un chat contigo; él sí puede llamar. No le suenan las llamadas de grupo ni sale en
  ellas (salvo que llame él), su tono no se oye alrededor y su cámara de delante enseña un cielo neutro (ni dimensión
  ni bioma). Una llamada perdida no abre un chat que no existía. Para admins, cada llamada queda en el registro de
  moderación (`[Moderación]` en el del servidor y `data/nova3_moderacion.dat`, en su propia cola de
  `moderacion.llamadas_maximo` llamadas, 2.000, que no echa ninguna acción): quién llamó a quién, si era vídeo y cuánto
  duró, nunca lo que se dijo ni se vio. Un **silenciado** o con el **móvil retenido** no llama, no coge y a quien le
  llama le sale «No disponible»; si estaba en una llamada (o le estaba sonando), se le corta al momento. Un
  **congelado** sigue en la llamada que tenía y coge las que le lleguen (así un admin puede llamarle), pero no empieza
  ninguna: le sale «Ahora no puedes llamar» y el chat le dice por qué.
- **Para admins**: el servidor decide quién está en cada llamada y solo reenvía voz y vídeo a los de esa llamada. El
  vídeo de la cámara de atrás pasa por el servidor con tope: `movil.llamadas.kbps_video` (640 kbps por llamada, sumando
  lo que sale hacia todos) y `movil.llamadas.kbps_total` (8192 kbps entre todas); lo que no cabe se tira y se sigue
  viendo la imagen anterior. Cada imagen se mira antes de reenviarla (que sea un JPEG, que no pase de 24 KB ni de
  320 px de lado, y 10 por segundo como mucho por persona), y a quien tiene la conexión atascada no se le manda. Las llamadas van en memoria: si el servidor se reinicia,
  se cortan.

## Minegram

- **Publicar**: botón **+** de la barra de abajo, eliges una de tus fotos (de la galería) y escribes el pie. Solo
  fotos tuyas, cada una una vez.
- **Inicio**: «Siguiendo» (lo tuyo y de quien sigues) y «Todo» (todo el servidor), por páginas al bajar. **Doble clic
  en la foto** = me gusta; el corazón de debajo lo da o lo quita; el bocadillo o el pie abren los comentarios.
- **Perfiles, seguir, buscar y avisos** (agrupados, como mucho 30, y un cartel cada 8 segundos como mucho).
- **Quién ve qué**: una foto publicada la puede bajar cualquiera con móvil mientras siga publicada; al borrar la
  publicación vuelve a ser privada. Borrar la foto de la galería borra su publicación.
- **Vanish**: como en la agenda, quien está en vanish es, para quien no puede verle, uno más que no está conectado: sale
  al buscar y se le puede seguir. Los avisos que provoca se apuntan sin cartel ni sonido para quien no puede verle.
- **Topes**: además de los de por segundo, 20 comentarios por persona en una misma publicación y 200 al día.
- **Para admins**: `data/nova3_minegram.dat` (con versión, conserva lo desconocido, escrito por tandas fuera del hilo
  del servidor; en cada tanda solo se rehace el NBT de lo que ha cambiado). Moderación desde el servidor, sin pantalla
  todavía: `Minegram.borrarPublicacion`, `Minegram.moderarComentario` (las dos dejan línea en el registro) y
  `Minegram.quienDaMeGusta`. Opciones: `movil.minegram.activa`, `movil.minegram.comentarios_por_publicacion`,
  `movil.minegram.comentarios_por_persona` y `movil.minegram.comentarios_al_dia`.

## Mapa y GPS

- **Lo explorado** lo pinta y lo guarda cada cliente: mira los chunks que tu juego tiene cargados (unas cuantas columnas
  por tic, primero lo nuevo y lo cercano), con los colores del mapa del juego y relieve. Va en la carpeta del juego,
  `nova3/mapa/<servidor o mundo>_<hash>/<dimensión>/`, en regiones de 512×512 bloques (un byte por columna). En memoria
  solo hay unas pocas regiones y solo tienen textura las que se están viendo (con tope por encima de lo que cabe con el
  zoom más lejano). En el Nether no se mira por encima del techo ni se baja a través de la roca: solo por aire.
- **Puntos guardados** (nombre y color) y **ubicaciones compartidas**: en el servidor, `data/nova3_mapa.dat`, escrito
  por tandas y fuera del hilo del servidor, con su copia `.bien` como los demás.
- **Compartir la ubicación** (15, 30 o 60 minutos) solo con quien sale en tu agenda. El servidor manda la posición que
  tiene de verdad, cada pocos segundos, solo a quien la ha recibido y solo mientras dure; se puede parar y caduca sola.
  Quien está en vanish es, para quien no puede verle, igual que un desconectado: su última posición de antes, y nada más.
  El aviso sale solo al empezar (no al alargar) y como mucho uno por pareja cada 10 minutos. Con la app o el compartir
  apagados se termina todo lo compartido y se olvidan las últimas posiciones.
- **GPS**: una flecha arriba en el HUD (debajo de las barras de jefe) hacia el punto, el sitio o la persona elegida, con
  la distancia; se quita sola al llegar. No sale sin móvil ni con la app Mapa apagada.

## Banco, Bizum y cajero

El dinero son **esmeraldas**: una esmeralda vale 1 y un bloque de esmeralda, 9. Cada jugador tiene un saldo guardado
en el servidor.

- **Cajero automático** (6 lingotes de hierro alrededor de un panel de cristal, redstone y un lingote de oro, en
  columna). Clic derecho y, en su pantalla, tecleas un importe y eliges **Ingresar** o **Retirar**, o usas **Ingresar
  todo** / **Retirar todo**. Es el único sitio donde las esmeraldas se convierten en saldo y al revés, y no hace falta
  móvil. Solo funciona delante de él, y **no en modo creativo** (el Bizum sí).
- Al retirar da los menos objetos posibles; **lo que no te cabe se queda en tu saldo** (nunca cae al suelo). Solo
  cuentan las esmeraldas corrientes de tu inventario: una con nombre no se toca.
- **App Banco** del móvil: el saldo, los movimientos y **Bizum** a cualquiera de tu agenda, conectado o no, con
  concepto. Quien lo recibe tiene su aviso. El móvil solo mueve saldo, no esmeraldas.
- **Qué comprueba el servidor:** todo. El cliente solo pide; el servidor mira tu inventario de verdad en cada
  operación, que sigues delante del cajero y que el importe vale. Ningún saldo baja de cero ni pasa de 999.999.999.999.
- **Si el servidor se cae:** el archivo del banco se escribe en el disco en el mismo tic en que cambia un saldo, y a
  quien mueve esmeraldas en el cajero se le guarda el inventario en ese momento. No puede quedar el saldo de antes con
  las esmeraldas de después (ni al revés).
- **Para admins:** cada movimiento queda en el registro del servidor con el prefijo `[Banco]`. Los saldos y los
  historiales están en `data/nova3_banco.dat`, dentro del mundo, aparte de los demás archivos del mod. En cada arranque
  en que se lee bien queda una copia al lado, `nova3_banco.dat.bien`. **Si un día no se puede leer**, se guarda una
  copia de cómo estaba (`.roto-<fecha>`) y **los cajeros y el Bizum quedan cerrados hasta reiniciar** (lo dice el
  registro, y a los op al entrar), en vez de seguir con los saldos a cero. Para recuperarlo: parar el servidor, copiar
  `nova3_banco.dat.bien` encima de `nova3_banco.dat` y arrancar (se pierde lo movido desde ese arranque); para empezar
  de cero, borrar `nova3_banco.dat`. A un admin en vanish se le puede hacer un
  Bizum como a cualquier desconectado, sin que nada lo delate. Los op ven y ajustan saldos desde el panel (sección Móvil).

## Tienda del servidor

Los admins ponen cosas a la venta desde el panel y los jugadores las compran desde el **móvil** (app **Tienda**),
pagando con su saldo del **banco**.

- **Comprar:** en la pestaña «Tienda» ves lo que hay, por categorías (las flechas cambian de categoría), con su precio
  por unidad, cuántas quedan y el tope por día si lo tiene. Tocas uno, eliges cuántas (algunos van por **lotes**, por
  ejemplo de 16 en 16) y ves el desglose: precio, comisión y total. «Comprar» y luego «Confirmar».
- **Lo que no cabe** en el inventario va a la pestaña **«Recoger»** (con un número en el icono): nunca cae al suelo.
  «Recoger lo que quepa» lo mete en el inventario cuando tengas sitio, **también con la tienda cerrada**: lo que ya
  pagaste se recoge siempre. Con demasiado por recoger (256 pilas) no se puede comprar hasta recogerlo; y no se pueden
  comprar de golpe más de 256 pilas (objetos que no se apilan): «compra menos unidades».
- **«Compras»:** tu historial, con lo que pagaste y la comisión.
- Sin móvil o con el móvil retenido no se compra; silenciado o en vanish, sí.
- **Qué comprueba el servidor:** todo, en el momento de comprar: que siga a la venta con el precio y la comisión que
  viste (si han cambiado, no se cobra y ves lo nuevo), la cantidad, el stock, tu tope del día y tu saldo. Si dos
  compran la última a la vez, solo uno se la lleva; el mismo paquete repetido no cobra dos veces. Lo que se entrega es
  siempre una copia del producto.
- **Si el servidor se cae:** al acabar el tic de cada compra (y de cada recogida) se escriben en el disco, por este
  orden, el banco, la tienda y tu inventario (una sola vez por tic aunque haya muchas compras), como en el cajero.
  Nunca puede quedar el objeto sin cobrar. Si algo falla justo después de cobrar, se deshace la compra y se te
  devuelve el dinero. En tu historial del banco las compras salen como «Compra en la tienda».
- **Qué puede hacer cada rango** (sección «Tienda» del panel):
  - **Op:** todo.
  - **Un rango con la sección Tienda:** puede ver la lista, **reponer** stock y **ocultar** productos. Para **poner a
    la venta** un objeto o **cambiar el precio, el lote, el tope o la categoría** de uno, su rango tiene que poder
    tener ese objeto en el **creativo por rango** (si no, la sección sería creativo sin límite y dinero de la nada).
  - **«Ventas»** (quién compró qué) es solo para op o para quien, además de la sección Tienda, tenga la sección
    Vanish: ahí se ve quién compra en vanish. Mirarlas queda apuntado en «Lecturas», como ver el banco de otro.
  - **El dinero no se vende por menos de lo que vale** (una esmeralda, 1; un bloque de esmeralda, 9), ni siquiera un op:
    se compraría y se ingresaría en el cajero.
- **Para admins (sección «Tienda» del panel**, op o un rango que la dé; precios y stock solo los toca quien la tenga):
  - En «Productos», **«Vender lo de la mano»**: pon en la mano lo que quieras vender (con su nombre, encantamientos,
    etc.), rellena precio por unidad, lote, stock (vacío = sin límite), tope por jugador y día (vacío = sin tope),
    categoría y si se ve en el móvil, y «Poner a la venta». No gasta lo que llevas. Al elegir un producto se puede
    cambiar el precio, el lote, el tope y la categoría (el objeto no, y **el stock tampoco**: se cambia con «Reponer»,
    para no pisar lo que se haya vendido mientras tanto), reponer o quitarlo de la venta (pide confirmación). El stock
    tiene que ser múltiplo del lote, y los objetos no pueden ocupar más de 12.000 bytes.
  - **No se puede vender** lo que lleva datos de admin (atributos, efectos a medida, botines, criaturas dentro...), un
    contenedor con cosas dentro, pociones de admin ni objetos de admin (bloques de comandos, barreras, huevos de
    criaturas, generadores, roca madre...). Valen nombres, descripciones, encantamientos normales, pociones normales y
    objetos gastados.
  - En «Ventas», el resumen del día (ventas, cobrado y comisión: se llevan aparte, no dependen del historial), quién
    compró qué y cuándo, y la **comisión**: un recargo de 0 a 50 % sobre el precio. **Se redondea hacia arriba en cada
    compra** (con un 1 % o un 50 %, hasta un producto de precio 1 paga 1 de comisión; con un 5 %, 10 de precio pagan 1).
    Empieza en 0. Lo recaudado se apunta pero no va a ninguna cuenta: sale de la economía.
  - El historial tiene un tope total (`tienda.historial_max`) y otro por comprador (`tienda.historial_por_jugador`):
    quien compra mucho pierde sus compras más viejas, no las de los demás.
  - Todo lo que hacen los admins queda en el registro de moderación con su nombre, y cada compra en el registro del
    servidor con el prefijo `[Tienda]`. Los datos están en `data/nova3_tienda.dat`; si un día no se puede leer, la
    tienda se cierra hasta reiniciar y no se escribe encima (para recuperarlo, como el banco: copiar
    `nova3_tienda.dat.bien` encima y arrancar).

## Panel de admins

Una pantalla para llevar el servidor sin escribir comandos. Se abre con su tecla (**N** por defecto, se cambia en
Controles → Nova 3) y solo si eres **op** o tienes un **rango** que te dé alguna sección: a los demás la tecla no les
hace nada. El servidor comprueba cada cosa que se pide desde el panel. Tiene el aspecto de las pantallas de opciones del juego
(botones, interruptores y listas de Minecraft); las secciones están en la fila de botones de arriba.

| Sección | Qué hace | Quién |
|---|---|---|
| **Jugadores** | Los conectados y su rango; dar o quitar el rango a cada uno | Solo op |
| **Rangos** | Crear, renombrar y borrar rangos: nombre, etiqueta, color, secciones del panel que da, **qué puede coger en creativo** y quién lo tiene | Solo op |
| **Vanish** | Un interruptor para ti (ver abajo) | Op, o un rango que la dé |
| **Mundo** | Hora (amanecer, mediodía, atardecer, medianoche) y clima (despejado, lluvia, tormenta) | Op, o un rango que la dé |
| **Eventos** | Piñata, aviso a todos, cuenta atrás, búsqueda del tesoro y carrera (ver abajo) | Op, o un rango que la dé |
| **Moderar** | Buscar a un jugador y congelarlo, silenciarlo, ver su inventario y su cofre de ender (los op, además, quitarle objetos), ir a su lado o traerlo, y su historial de moderación | Op, o un rango que la dé |
| **Reportes** | Lo que mandan los jugadores desde la app Ayuda o con `/ayuda`: atenderlo, ir allí o al jugador, moderar a quien reportan y responder (le llega al móvil) | Op, o un rango que la dé (lo que va contra un admin, solo op) |
| **Móvil** | De un jugador: leer sus chats, ver y ajustar su saldo, ver y borrar sus fotos (y reproducir sus vídeos), borrar sus publicaciones y comentarios de Minegram, quitarle el móvil; y el registro de lecturas | Solo op |

- **Rangos:** son de Nova 3 (no hace falta LuckPerms). Hasta 32; un jugador tiene como mucho uno. La **etiqueta** del
  rango sale delante del nombre en el chat, en el tabulador y encima de la cabeza, sin tocar los equipos del marcador.
  Un rango nunca puede dar las secciones Jugadores ni Rangos: repartir permisos es cosa de los op.
- **Vanish:** no sales en el tabulador, no se ve tu nombre encima, no se anuncia tu entrada ni tu salida, no cuentas en
  la lista de servidores ni en `/list`, y tus muertes y logros no salen en el chat. **Tu cuerpo se sigue viendo**: no es
  invisibilidad. Los op y quien tenga la sección Vanish te ven marcado con «(vanish)». Se guarda al salir. Tapa, no es
  un secreto total: lo que escribas en el chat se ve, `@a` y los demás selectores te incluyen, y un cliente modificado
  puede saber que estás.
- **Vanish y minimapas:** quien está en vanish no sale en el minimapa de los demás (Xaero's Minimap y World Map,
  JourneyMap, VoxelMap, FTB Chunks). Va en el cliente y no depende de que el minimapa esté instalado. **No se ha podido
  probar con los minimapas en marcha**: la primera vez, con cada minimapa que uséis, mirad con dos cuentas que (1) el
  juego arranca, (2) el que está en vanish no sale en el radar ni en el mapa grande de un jugador normal, (3) sí sale
  en el de un op y (4) se le sigue viendo en el mundo. Si alguno le enseña, decidlo con la versión del minimapa.
- **Creativo por rango:** en Rangos → «Permisos» se enciende «Limitar el creativo» y se eligen pestañas enteras del
  creativo u objetos sueltos. Quien tiene ese rango (y no es op) no puede sacar del creativo nada más: lo comprueba el
  servidor en cada objeto, también por dentro (cofres con cosas) y al clonar con el clic central. En su pantalla del
  creativo solo ve lo que puede coger. El servidor guarda la lista de objetos tal como la resolvió el panel del op: si
  un mod añade objetos a una pestaña marcada entera, hay que abrir el rango y guardar para que entren (el panel avisa).
  - **Los datos del objeto también cuentan.** Solo pasa lo que el creativo pone de por sí o lo que queda al usar las
    cosas: desgaste, nombre y descripción, encantamientos hasta su nivel máximo, las pociones del juego, el vuelo de un
    cohete, el toque de un cuerno, el dibujo de un cuadro o de un estandarte, y cofres con objetos de la lista. Un
    cofre con botín, un arma con atributos, una poción con efectos a medida o un huevo con otra criatura no pasan.
  - **La lista guarda objetos, no variantes:** con la poción en la lista valen todas las pociones del juego.
  - **Con límite, en creativo no se usa ni se coloca lo que no está en la lista**, aunque sea tuyo: no se gastaría.
  - **Lo que está en la lista es infinito**, y lo que se fabrique o se cambie con ello se consigue igual: hay que
    elegir la lista contando con eso.
- **Eventos:** la **piñata** (un jugador conectado suelta chuches cuando otro le pega; un minuto, con barra y cuenta
  atrás, tope de chuches y botón de parar), el **aviso a todos** (texto corto en grande) y la **cuenta atrás**. Queda
  en el registro del servidor quién lanza cada uno. La piñata no da ventaja: solo se le anulan los golpes de otros
  jugadores (una caída o un monstruo le hacen daño como siempre) y mientras lo es no puede hacer daño a otros
  jugadores. Entre una piñata y la siguiente hay una espera de 2 minutos, y quien no es op no puede elegirse a sí mismo.
- **Búsqueda del tesoro y carrera** (también en Eventos, como «Tesoro» y «Carrera»). En «Preparar», la búsqueda apunta **cofres del tesoro** (hasta
  10) donde miras (no aparecen en el mundo hasta el «¡Ya!» y se quitan al acabar; mientras, los admins ven su sitio
  con un marcador), y la carrera marca la **salida**, hasta 8 **puntos de control** (en orden) y la **meta** donde
  estás. En «Premios», para los tres primeros: un objeto de la lista de la configuración (con tope de cantidad) y/o
  dinero del banco (solo si la lanza un op, con tope por puesto y un tope al día por cada op; sale en el registro
  `[Banco]` con quien la lanzó como autor). Con menos de 3 participantes se juega, pero sin premios (se avisa al
  lanzarla). Al lanzarla todos ven un
  título, 3‑2‑1, «¡Ya!» y una barra con el tiempo; los puntos y la meta tienen un haz de partículas que se ve de lejos (solo
  lo ven quienes juegan y los admins, y a quien está encima no le tapa la vista) y los cofres brillan solo de cerca. Al acabar, título con quien gana (y, a cada uno del podio, su
  puesto) y los tres primeros con sus tiempos en el chat; si dos llegan en el mismo instante, gana quien cruzó antes.
  - **Quién juega:** los conectados al lanzarla, menos quien la lanza, los que están en vanish, en creativo o
    espectador; en la búsqueda, tampoco los ops ni quien tiene la sección Eventos (pueden ver dónde están los cofres);
    en la carrera sin «A la salida», solo quien está en la dimensión del recorrido. Quien entra después no juega, y
    quien se desconecta más de un minuto queda fuera (aunque vuelva).
  - **Lo decide el servidor**, con la posición que él tiene de cada jugador: los puntos cuentan en orden (pasando a
    menos de 3 bloques), y queda fuera quien se teletransporta (un comando, una perla de Ender, la fruta coral…: lo
    avisa el propio juego, no se adivina por la distancia), se pone en creativo o espectador o entra en vanish; en la
    carrera, también quien cambia de dimensión o muere. Un cofre solo
    cuenta si se abre de verdad (clic derecho) desde 5 bloques como mucho; cada cofre da premio una vez y desaparece,
    y cada jugador encuentra uno como mucho.
  - **El cofre del tesoro no tiene objeto**: no se fabrica, no está en el creativo, el clic central no da nada, no se
    rompe en supervivencia ni con explosiones, los pistones no lo mueven y no suelta nada. Solo lo rompe, en creativo,
    quien tiene la sección Eventos; si se rompe durante la búsqueda, deja de contar. «Quitar cercano» quita también un
    cofre del tesoro que estés mirando aunque no esté apuntado (una copia con `/clone`). Lo preparado se guarda en `data/nova3_competicion.dat`.
  - Solo una de las dos a la vez, se puede parar desde el panel y entre una y la siguiente hay una espera de 2 minutos.
    En la búsqueda se pueden mandar pistas a todos y, si se elige, cada minuto sale «caliente / frío».
- **Dónde se guarda:** `data/nova3_rangos.dat`, dentro del mundo (rangos, quién tiene cuál y quién está en vanish).
- **Moderar y Móvil:** lo decide todo el servidor en el momento de cada acción. Quien no es op no puede ver el
  inventario de un op, ni ir a él, ni traerlo; nadie congela, silencia ni quita el móvil a un op, ni se quita a sí mismo
  un castigo. **Un castigo que puso un op solo lo quita (o lo cambia) un op**; lo que puso un moderador de rango lo puede
  quitar otro. Solo se castiga (o se ajusta el saldo) a gente que el servidor conoce, y nadie se ajusta su propio saldo.
  Un admin congelado no puede hacer nada desde el panel salvo mirar. Los botones que no se pueden usar dicen por qué.
  Los castigos se guardan (si sales castigado, vuelves castigado) y el silencio y el móvil caducan solos.
  - **Congelado:** el servidor tira lo que mande su cliente: si se mueve, vuelve a su sitio; no rompe, no pone, no usa
    objetos ni entidades, no abre contenedores, no suelta ni mueve objetos y no le echan por «volar». De los comandos
    solo puede `/msg`, `/tell`, `/w`, `/me`, `/teammsg`, `/list`, `/help` y `/ayuda` (así tampoco valen los de teletransporte de
    otros mods). Al congelarle se le baja de la montura y deja de usar lo que tuviera en la mano (comer, tensar el
    arco...). Tampoco escribe en carteles ni libros, no coge bloques con la rueda y los portales no le cambian de
    dimensión. Lo que sí puede pasarle: una perla de ender lanzada antes.
  - **Silenciado:** ni chat del juego ni `/msg`, `/tell`, `/w`, `/me`, `/teammsg`, `/say`; ni chats del móvil (tampoco
    mandar fotos o ubicaciones, ni crear grupos), ni comentarios, pie de foto ni presentación en Minegram (sí publicar
    una foto sin pie o quitar la presentación), ni carteles ni libros. Se le dice cuánto le queda.
  - **Sin móvil:** se le apaga lo que tuviera encendido (la linterna, el selfie, las ubicaciones que compartía y las
    fotos que estuviera subiendo o bajando) y no se vuelve a encender hasta que se lo devuelvan. Los mensajes que le
    lleguen se guardan sin avisarle; al devolvérselo le llegan sus chats con lo que no ha leído. El cajero sigue
    funcionando (no es del móvil).
  - **Inventario:** se ve en un cofre del juego que no se puede tocar (el servidor ignora cualquier clic en él). «Quitar»
    (solo op) es aparte: comprueba que el objeto siga ahí, lo pasa al inventario del op (lo que no cabe, a sus pies,
    también en creativo) y queda apuntado con sus datos resumidos y dónde ha acabado.
  - **Banco:** ajustar pide motivo (40 letras como mucho) y tiene un tope por ajuste (`moderacion.ajuste_maximo`,
    100.000); sale en el historial de la cuenta como «Ajuste del banco» con el motivo, y en `[Banco]` con quién lo hizo.
  - **Fotos, vídeos y Minegram:** los vídeos salen en la galería del jugador con lo que duran y, en grande, se
    reproducen en el panel (play/pausa y barra de tiempo); se piden por el panel (`ver_video`) y cada reproducción de un
    vídeo ajeno se apunta como lectura (el mismo vídeo, una vez cada 10 minutos por admin). Es la única vía: por el
    móvil, un admin solo ve los vídeos que vería sin serlo (suyos, de sus chats o publicados). Borrar una foto o un vídeo
    quita sus archivos (`.jpg` o `.vid` y la miniatura), su publicación de Minegram y, en los chats donde se mandó, el
    mensaje que solo la llevaba a ella (si el mensaje tenía texto, se queda el texto); quien tenga ese chat abierto, y el
    panel del admin, lo ven al momento.
  - **Quitar el móvil y vídeos:** se cortan el vídeo a medio subir, los que se están bajando, el que espera turno para
    validarse y el que se está validando (acaba, pero no se guarda aunque le devuelvan el móvil antes); en su juego se tira lo que estuviera grabando. El
    silencio tampoco deja mandar un vídeo a un chat ni publicarlo con pie.
  - **Registro:** cada acción va al registro del servidor (`[Moderación] …`) y a `data/nova3_moderacion.dat` (guarda
    las últimas `moderacion.registro_maximo` líneas, 5.000). Las lecturas de la lista de chats, de chats, fotos privadas,
    galerías y bancos de otros se apuntan siempre, **cada página**, también las de los op, y el jugador no se entera;
    van en su propia cola (las últimas `moderacion.lecturas_maximo`, 5.000), así que por muchas acciones que se hagan
    nunca se borra una lectura. Los op las ven en Móvil → «Lecturas» y en el historial de cada jugador; quien no es op
    solo ve en el historial lo de la sección Moderar.
  - **Llamadas:** en Móvil → «Llamadas», el historial de llamadas del jugador (el mismo que ve él en Recientes, las 50
    últimas): con quién o qué grupo, si la hizo, la recibió o la perdió, si era videollamada, cuándo y cuánto duró. Cada
    página queda apuntada como lectura.
- **Reportes:** un jugador manda un reporte desde la app **Ayuda** (tipo, a quién si es contra alguien, qué pasa en
  300 letras como mucho y, si quiere, una foto o un vídeo de su galería; su posición y dimensión van solas) o, si no tiene el móvil

  (o se lo han retenido), con **`/ayuda <texto>`**. Los silenciados y los congelados también pueden. Topes por jugador:
  3 sin cerrar a la vez (`reportes.abiertos_maximo`), uno cada 60 segundos (`reportes.segundos_entre`) y 10 al día
  (`reportes.por_dia`); y entre todos, como mucho 200 sin cerrar (`reportes.abiertos_total`): al llegar se rechazan
  con su motivo.
  - **Aviso:** a los admins conectados que pueden verlo (también en vanish) les llega un mensaje en el chat, solo para
    ellos y con sonido; un clic en él ejecuta `/reportes <número>`, que vuelve a mirar el permiso y abre el panel en ese
    reporte. Como mucho `reportes.avisos_por_minuto` (6) avisos por minuto entre todos; los que pasen llegan juntos en
    un «N reportes nuevos» (clic: `/reportes`, que abre la sección). La pestaña dice cuántos hay sin atender.
  - **En el panel:** lista con filtro (abiertos, los que atiendo, cerrados) y, de cada uno, la foto (se puede ampliar)
    y, en una zona que se desplaza con la rueda, dónde y cuándo, el texto y la respuesta, enteros; **Atender** (te lo
    quedas; si ya lo atiende otro admin, pide confirmación y a él le llega un aviso), **Ir allí**, **Ir al jugador**,
    **Moderar a…** (abre Moderar con quien reportan, si tienes esa sección), **Responder y cerrar** (300 letras) y
    **Reabrir**.
  - **Quién ve qué:** un reporte **contra un admin** (op, o con un rango que dé alguna sección, al hacerlo o ahora)
    solo lo ven los op, y **el reportado nunca** lo ve, lo atiende ni recibe su aviso, aunque sea op: si no hay otro op
    conectado, espera, y lo dice el registro del servidor. Desde el móvil cada uno ve solo los suyos. La foto adjunta la
    ve quien puede ver el reporte, y cada vez queda en el registro de lecturas con el número del reporte. Un vídeo
    adjunto se reproduce en el panel (con reproducir/pausa y la barra del tiempo) y se apunta igual, como «Vio su vídeo
    … (reporte #n)»; por el móvil no le llega a nadie más que a su autor. Si su autor la

    borra de la galería con el reporte sin cerrar, sale de su galería pero el archivo se guarda para los admins («el
    autor la borró de su galería») hasta que se cierre; entonces se borra de verdad.
  - **La respuesta** le llega al jugador al móvil (cartel, sonido y número en el icono) y al chat. Si quien responde
    está en vanish, firma «el staff».
  - **Registro:** atender (y a quién se lo quitó), ir allí, ir al jugador, responder y reabrir van al registro de
    moderación con quién lo hizo. Crear un reporte lo hace un jugador: va solo al registro del servidor (`[Reportes]
    ...`) y al archivo, para que muchos reportes no echen de la cola ninguna acción de moderación. Se guardan en
    `data/nova3_reportes.dat`; de los cerrados, los `reportes.cerrados_maximo` (1.000) que se cerraron más tarde.

## Pociones

Pociones nuevas con su efecto, su icono y su color. Todas tienen versión normal y larga (y fuerte, nivel II, las que
lo dicen), y salen solas en arrojadiza, persistente y flecha, como las del juego. **Lo decide todo el servidor**: el
cliente solo dibuja lo que el servidor le cuenta de quien tiene cerca. La leche y morir lo quitan todo.

- **Gigante** (×2; fuerte ×3) y **enano** (×½; fuerte ×⅓): cambian la caja, los ojos, la cámara, el alcance, el paso y
  el salto, y se ven así para todos. El gigante empuja el triple y, al caer de 3 bloques por su tamaño (×2: 6; ×3: 9; un salto
  normal no cuenta), da un **pisotón** (daño alrededor sin romper bloques; uno cada 2 segundos como mucho); el enano
  recibe ×1,5 de daño y cabe por huecos pequeños. **Nunca te quedas atascado**: si al crecer no cabes, te lleva a un
  sitio libre cercano al que se llegue por aire (nunca al otro lado de una pared) y sin peligro (ni lava, ni fuego, ni
  cactus, ni polvo de nieve, ni agua), o espera (y te avisa) hasta que quepas. El alcance del gigante para bloques llega
  hasta 5 (lo que acepta el servidor). Al reconectar o cambiar de dimensión sigues del mismo tamaño. Las monturas y
  los jinetes gigantes o enanos se enganchan a su escala; el soporte de armadura no cambia de tamaño.
- **Espejismo** (solo admins): los demás te ven con la piel y el nombre de otro jugador conectado al azar (el chat y el
  tabulador no cambian; la etiqueta de rango no se copia y la puntuación de debajo del nombre es la del imitado). Nadie
  se disfraza de un admin (op o con un rango que dé alguna sección del panel) ni de alguien en vanish: si el imitado
  entra en vanish, se deja de imitar al momento.
- **Ecolocalización**: lo ves todo negro; cada sonido cercano lanza una onda que dibuja un momento las aristas de los
  bloques y las siluetas de lo que toca (no las de lo que es invisible para ti). **Agáchate para dar una palmada** que lo ilumina todo alrededor. La visión
  nocturna no lo anula.
- **Sed de sangre** (solo admins): a puño limpio pegas muy fuerte y empujas muchísimo; con algo en la mano no pegas.
  Contra jugadores, el daño y el empujón tienen tope; una criatura con sed de sangre también tiene tope en lo que pega
  de más a un jugador. Rompes bloques más rápido. Quien muere así revienta en una nube (sin sangre).
- **Niebla viviente**: niebla a tu alrededor y los monstruos no te fijan como objetivo a más de 3 bloques.
- **Cupido**: dos criaturas con cupido se atraen hasta juntarse (corazones): un jugador nota a su pareja a 32 bloques o
  menos, cualquier otra criatura a 16. Si la pareja es un jugador, solo con el PvP del servidor encendido, y el tirón a
  un jugador tiene tope. **Agachado te resistes**: el tirón es mucho menor y puedes alejarte despacio. **Enemigo**: dos con
  enemigo se hacen daño cada segundo al estar a 5 bloques o menos, el doble si están pegados.
- **Rebote**: al caer rebotas como en un bloque de slime, sin daño (agachado no rebotas). **Luna**: un cuarto de la
  gravedad, saltos altísimos y caída lenta. **Pies de hielo**: hielas el agua al andar, como Paso helado (el hielo se
  derrite solo). **Burbuja**: flotas en una pompa que sube despacio hasta unos bloques del suelo (agachado bajas); un
  golpe la revienta y caes sin daño.
- **Mareo**: la cámara se balancea y al andar vas en zigzag (con el ajuste «Efectos de distorsión»). **Controles
  cambiados**: delante es detrás e izquierda es derecha; pensada para tirarla en arrojadiza.
- **Huellas**: dejas un rastro de pisadas en el suelo que los que están cerca ven durante 30 segundos.
- **Imán**: atraes los objetos sueltos que ves a 6 bloques o menos (la fuerte, 10); la experiencia no (el juego ya la
  atrae). Agachado no atraes. No roba: no atrae lo que ha tirado otro jugador, lo que es para otro ni lo que otro ha
  soltado al morir, ni lo que está más cerca de otro jugador que de ti.
- **Sepia** (la fuerte, en **blanco y negro**) y **ciego al color** (como ve alguien con deuteranopía): solo cambia tu
  pantalla.
- **Fantasma** (solo admins): los demás solo te ven de reojo, en el borde de su pantalla; mirado de frente no estás (ni
  tu sombra, ni lo que llevas, ni tu nombre, ni las llamas si ardes). Los monstruos no te eligen como objetivo, salvo
  si les pegas.
- **Miedo** (solo admins): alucinaciones que solo ves tú (sonidos a tu espalda, sombras que cruzan, un monstruo quieto
  que te mira de reojo y desaparece si lo miras) y todo en verde enfermizo. Nada parpadea deprisa.
- **Estática** (solo admins): interferencia en tu pantalla y en tu sonido, chispas alrededor y un calambre a quien
  tocas (con espera; contra jugadores, solo con PvP y con tope). A tu montura, tus pasajeros y tus mascotas no. El
  grano y los parpadeos van con el ajuste «Efectos de distorsión».
- **Sedante** (solo admins): más lento y con los párpados pesados; la fuerte te **duerme** tumbado en el suelo (no te
  mueves, ni pegas, ni usas objetos). No es dormir en una cama: no cuenta para saltarse la noche ni cambia el sueño de
  los demás. Te despierta cualquier golpe de alguien, el fuego, el veneno, ahogarte o un poco de daño sumado (te queda
  la flojita), así que nadie muere dormido sin enterarse. Tiene tope de duración.
- **Camaleón** (solo admins): quieto casi no se te ve; al moverte o pegar, se te ve más (y de cerca, algo más).
- **Visión térmica** (solo admins): el mundo en tonos fríos y los seres vivos a 24 bloques o menos, a través de las
  paredes, con un contorno de calor. No revela a quien está en vanish ni a quien es invisible.
- Fantasma y camaleón no esconden el nombre a los admins que pueden ver el vanish. Camaleón, visión térmica y sedante
  tienen tope de duración. Los efectos de pantalla se apagan solos con un paquete de shaders de Iris (te lo dice).
- Fantasma y camaleón son solo dibujo: aún te delatan el sonido de tus pasos y de lo que haces, las partículas al
  correr o caer, los minimapas de otros mods (que pintan a los jugadores cercanos) y los mobs que eligen objetivo con
  su «cerebro» (piglins, aldeanos, warden...) en vez de la forma de siempre. Un cliente trucado puede verte igual.
- **PvP**: sin el PvP del servidor, las pociones molestas o dañinas de Nova 3 (mareo, controles cambiados, sedante,
  estática, miedo, enemigo, enano...) que otro jugador te tire (arrojadiza, persistente, flecha) no te hacen nada. Las
  tuyas sí, y las buenas también.
- Un admin en vanish no se ve afectado por el cupido ni el enemigo de otros.
- **Comando** (solo op): `/nova3 pocion dar <objetivos> <poción> [segundos] [nivel]` y
  `/nova3 pocion quitar <objetivos> [poción]`. `/effect` también vale.

**Recetas** (soporte de pociones). Redstone alarga, polvo de piedra luminosa potencia (si tiene fuerte), pólvora y
aliento de dragón como siempre. Ninguna choca con las del juego.

| Poción | Se hace con | Fuerte |
|---|---|---|
| Gigante | Poción rara + champiñón rojo | sí |
| Enano | Poción rara + champiñón marrón (o gigante + ojo de araña fermentado) | sí |
| Ecolocalización | Poción rara + fragmento de eco | no |
| Niebla viviente | Poción rara + saco de tinta | no |
| Cupido | Poción rara + pétalos rosas | sí |
| Enemigo | Cupido + ojo de araña fermentado | sí |
| Rebote | Poción rara + bola de slime | no |
| Luna | Poción rara + calcita | no |
| Pies de hielo | Poción rara + hielo compacto | sí |
| Burbuja | Poción rara + pepino de mar | no |
| Mareo | Poción rara + patata venenosa | sí |
| Controles cambiados | Mareo + ojo de araña fermentado | no |
| Huellas | Poción rara + barro | no |
| Imán | Poción rara + hierro en bruto | sí |
| Sepia (fuerte: blanco y negro) | Poción rara + tinte marrón | sí |
| Ciego al color | Poción rara + tinte gris claro | no |
| Espejismo, sed de sangre, fantasma, miedo, estática, sedante, camaleón, visión térmica | **sin receta**: solo admins (creativo de op y comando) | sedante y miedo |

Las de admin no salen por ningún camino de supervivencia (sin receta, los aldeanos tampoco las venden) ni en el creativo
con límite de un rango, aunque el rango tenga las pociones en su lista.

## Configuración

Todo está en **`config/nova3-servidor.toml`**, en la carpeta del servidor. Cada opción lleva encima un comentario en
español que explica qué hace. Los cambios se aplican al reiniciar. Si borras una línea, vuelve con su valor por
defecto; un valor que no vale también vuelve al de defecto y se avisa en el registro.

- Un interruptor por cada app del móvil (`movil.<app>.activa`) y por cada sección del panel de admins
  (`panel.<sección>.activa`).
- El alcance de la linterna (`movil.linterna.alcance`).
- El creativo por rango (`creativo.por_rango.activo`) y los eventos: un interruptor por evento
  (`eventos.<evento>.activo`), la piñata (`eventos.pinata.segundos`, 60; `eventos.pinata.chuches_por_segundo`, 4;
  `eventos.pinata.chuches_total`, 80; la espera entre piñatas `eventos.pinata.espera`, 120 segundos; y la lista
  `eventos.pinata.chuches`, entre comillas, con el id de cada objeto y `*peso`) y el máximo de la cuenta atrás
  (`eventos.cuenta.maximo`, 300). La búsqueda y la carrera: lo más que duran (`eventos.competir.max_minutos`, 30), los
  objetos que se pueden dar de premio (`eventos.competir.premios`, lista de ids), los topes por puesto
  (`eventos.competir.max_objetos`, 16; `eventos.competir.max_dinero`, 1000), el dinero de premio que puede dar cada op
  al día (`eventos.competir.max_dinero_dia`, 3000), los participantes mínimos para que haya premios
  (`eventos.competir.min_participantes_premio`, 3), la espera de cada una
  (`eventos.busqueda.espera` y `eventos.carrera.espera`, 120 segundos), cada cuánto sale «caliente / frío»
  (`eventos.busqueda.caliente_cada`, 60) y a cuántos bloques cuenta un punto de la carrera (`eventos.carrera.radio`, 3).
- Los límites de los chats: largo de un mensaje (`movil.chats.mensaje_largo`, 256), mensajes guardados por chat
  (`movil.chats.mensajes_por_chat`, 500; los más viejos se van borrando), gente por grupo
  (`movil.chats.gente_por_grupo`, 16) y grupos por jugador (`movil.chats.grupos_por_jugador`, 20).
- Las fotos: cuántas puede tener cada jugador (`movil.fotos.por_jugador`, 200), lo que puede ocupar cada una
  (`movil.fotos.max_kb`, 600) y entre todas (`movil.fotos.max_total_mb`, 2048), y a los cuántos días sin entrar se
  borran las de un jugador al arrancar (`movil.fotos.dias_sin_entrar`, 0 = nunca).
- El mapa: puntos por jugador (`movil.mapa.puntos_por_jugador`, 50), cada cuántos segundos se manda la ubicación
  compartida (`movil.mapa.segundos_ubicacion`, 3) y si se puede compartir (`movil.mapa.compartir_ubicacion`, true).
- Las llamadas: el interruptor de la app (`movil.llamadas.activa`), gente en una de grupo (`movil.llamadas.max_grupo`,
  6), vídeo por llamada y en total (`movil.llamadas.kbps_video`, 640; `movil.llamadas.kbps_total`, 8192) y segundos de
  tono antes de darla por perdida (`movil.llamadas.segundos_tono`, 30).
- Los reportes: sin cerrar a la vez por jugador (`reportes.abiertos_maximo`, 3), segundos entre dos
  (`reportes.segundos_entre`, 60), por día (`reportes.por_dia`, 10), cerrados guardados (`reportes.cerrados_maximo`, 1000),
  sin cerrar entre todos (`reportes.abiertos_total`, 200) y avisos por minuto a los admins (`reportes.avisos_por_minuto`, 6).
- El banco: máximo por Bizum (`banco.bizum.maximo`, 10000), máximo que un jugador puede enviar al día
  (`banco.bizum.maximo_al_dia`, 50000), movimientos guardados por jugador (`banco.historial`, 200) y un interruptor para
  los cajeros (`banco.cajero.activo`).
- La tienda: un interruptor (`tienda.activa`), productos a la venta a la vez (`tienda.max_productos`, 200), unidades
  por compra (`tienda.max_por_compra`, 64), ventas guardadas en el historial (`tienda.historial_max`, 2000), las de cada comprador
  (`tienda.historial_por_jugador`, 200) y lo más que puede costar una unidad (`tienda.precio_maximo`, 1000000).
- Las pociones: un interruptor por poción (`pociones.<poción>.activa`; apagada, nadie puede tener su efecto) y los
  topes contra jugadores: daño por puñetazo de la sed de sangre (`pociones.sed_de_sangre.tope_jugadores`, 10), daño por
  segundo del enemigo (`pociones.enemigo.tope_jugadores`, 2), daño del pisotón (`pociones.pisoton.tope_jugadores`, 4) y
  del calambre de la estática (`pociones.estatica.tope_jugadores`, 2), en medios corazones; y lo más que duran la visión
  térmica (`pociones.vision_termica.segundos_max`, 60), el camaleón (`pociones.camaleon.segundos_max`, 120) y el sedante
  (`pociones.sedante.segundos_max`, 90). El de la estática va de 0 a 2: el calambre nunca quita más.

## Compilar desde el código

```bash
./gradlew clean build runGametest
```

El `.jar` queda en `build/libs/`. Hace falta un JDK 25 para ejecutar Gradle (el mod se compila para Java 17).
