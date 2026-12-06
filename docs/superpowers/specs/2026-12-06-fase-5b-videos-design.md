# Nova 3 · Fase 5b: vídeos cortos

Fecha: 2026-12-06 · Estado: el dueño eligió hacerlo («Hagamos del 1 al 5»). Propuestas de quien lo construye; se
pueden cambiar. Base: la cámara de la fase 5 (`2026-12-04-fase-5-camara-design.md`), que ya dejó dicho: «fotogramas a
ritmo fijo de tiempo real (para que duren lo que tienen que durar aunque el juego vaya a pocos FPS), a menor
resolución y con su propio tope».

## Por qué
En Miscelánea los vídeos cortos salían negros y duraban mal cuando el juego iba a pocos FPS.

## Qué entra
- **Grabar** desde la app Cámara (normal o selfie, con mano o palo): un modo Foto/Vídeo; mantener el disparador o
  pulsarlo para empezar y parar; hasta **15 s** (configurable); contador y punto rojo en el visor.
- **Cómo se graba**: fotogramas a **ritmo fijo de tiempo real** (propuesta: 10 por segundo), cada uno con su marca de
  tiempo, a menor resolución (propuesta: 360×480, vertical como las fotos), sin el HUD ni el móvil, con el filtro
  elegido. Si el juego va a menos FPS, se repite el último fotograma para que el vídeo dure lo que tiene que durar. No
  debe dar tirones (leer pequeño, comprimir fuera del hilo del juego).
- **Sin sonido** en esta fase (el sonido del juego no se puede grabar de forma fiable; queda apuntado).
- **Guardar en el servidor** como las fotos: un archivo por vídeo (fotogramas JPEG en un contenedor propio con su
  índice de tiempos, o MJPEG), validado y recomprimido en el servidor, con su miniatura (el primer fotograma), en la
  misma galería. Topes propios: tamaño por vídeo (propuesta 4 MB), vídeos por jugador, y cuentan en el tope total de
  disco de las fotos.
- **Ver**: en la galería (con icono de vídeo y duración), en los chats (se pueden mandar como las fotos) y en Minegram
  (se pueden publicar). Reproducción en bucle o con play/pausa y barra de tiempo, a su velocidad real.
- **Subida y bajada por trozos** con las piezas comunes (`Subidas`/`Bajadas`), que ya no pueden quedarse en 4 MB en
  memoria: la bajada de un vídeo se lee del disco a trozos, no entero.
- Mismas reglas de privacidad que las fotos (`Fotos.puedeVer`).

## Lo que sería un fracaso
- Un vídeo negro, a cámara rápida o lenta, o que dé tirones al grabar.
- Que un cliente trucado llene el disco o la memoria del servidor con vídeos.
