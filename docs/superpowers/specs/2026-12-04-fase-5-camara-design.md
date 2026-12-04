# Nova 3 · Fase 5: cámara y galería

Fecha: 2026-12-04 · Estado: el dueño pidió seguir («Dale»). Lo que ya decidió con él está en el diseño general
(`2026-12-04-nova3-base-peluches-movil-design.md`, apartado «Cámara y videollamadas»); lo demás son propuestas de
quien lo construye y se pueden cambiar.

## Por qué

En Miscelánea la cámara salía **negra**, con **muy mala calidad** e iba **a trompicones**. El fallo de fondo era
cómo se copiaba la imagen (a mitad de dibujado, con un mixin, a baja resolución). Esta fase lo hace de nuevo desde la
base para que no vuelva a pasar, también con shaders (Iris).

## Decidido con el dueño

- **El visor no copia nada**: la pantalla del móvil deja un hueco por el que se ve el mundo tal como lo dibuja el
  juego (a tus FPS, con tu calidad y tus shaders). Nunca puede salir negro.
- **Selfie** con la vista frontal en tercera persona.
- **La foto** se hace con el mismo mecanismo que F2 (la imagen final del fotograma), sin el HUD ni el móvil en ese
  fotograma.
- **Los filtros** se aplican a la foto ya hecha.

## Qué entra (propuestas)

1. **App Cámara**: visor por el hueco, disparador, cambiar a selfie, filtros para elegir antes de disparar con la
   vista previa aplicada a la foto recién hecha (Normal, Blanco y negro, Sepia, Vivo, Cálido, Frío, Antiguo), y un
   flash blanco y sonido al disparar. Al sacar la foto se ve un instante su miniatura.
2. **Calidad**: la foto se recorta al formato del visor y se guarda a buena resolución (propuesta: el lado largo a
   1280 px como mucho, JPEG de buena calidad), nunca a 180×320.
3. **Las fotos se guardan en el servidor**, en archivos aparte dentro del mundo (`nova3/fotos/<id>.jpg`, no dentro
   de un `SavedData`), con un índice (dueño, fecha, tamaño). Se suben por trozos (un paquete del cliente al servidor
   no puede pasar de 32 KB). El servidor comprueba que es una imagen de verdad, su tamaño y sus medidas.
4. **App Galería**: tus fotos en cuadrícula (miniaturas, que se piden por páginas), verla a pantalla completa,
   borrarla y **mandarla a un chat**. Las fotos se guardan en caché en el cliente para no bajarlas cada vez.
5. **Fotos en los chats**: un mensaje puede llevar una foto (el hueco `adjunto` que dejó la fase 3). Se ve la
   miniatura en la burbuja y, al tocarla, a pantalla completa.
6. **Privacidad**: una foto solo la puede bajar su dueño y los miembros de los chats donde se ha mandado. El servidor
   lo comprueba en cada petición. Queda una puerta para que más adelante los admins puedan verlas (moderación).
7. **Límites en la configuración**: fotos por jugador (propuesta: 200) y tamaño máximo de cada foto (propuesta: 600 KB).
   Al llegar al tope, hay que borrar alguna para sacar más.
8. **Base común**: un canal de envío por trozos reutilizable (lo que la revisión pidió antes de las fotos), para que
   Minegram (fase 6) lo use igual.

## Qué se deja para después (fase 5b)

- **Vídeos cortos.** Se harán sobre esta misma base: fotogramas a ritmo fijo de tiempo real (para que duren lo que
  tienen que durar aunque el juego vaya a pocos FPS), a menor resolución y con su propio tope. Esta fase deja la base
  lista pero no graba vídeo.

## Lo que sería un fracaso

- Una foto negra, congelada o borrosa, con o sin shaders.
- Que el juego dé tirones al hacer una foto o que el servidor se resienta al recibirla.
- Que alguien pueda ver fotos que no son suyas ni le han mandado, o llenar el disco del servidor.
