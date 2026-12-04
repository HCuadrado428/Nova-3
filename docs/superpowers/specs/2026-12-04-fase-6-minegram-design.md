# Nova 3 · Fase 6: Minegram

Fecha: 2026-12-04 · Estado: el dueño pidió seguir («Dale»). Propuestas de quien lo construye a partir de cómo era en
Miscelánea («la red social del servidor: publicaciones con pie de foto, me gusta con doble clic, comentarios,
seguidores, perfiles y notificaciones»). Se pueden cambiar.

## Qué entra

- **Publicar** una foto de la galería con un pie de foto (texto corto). La foto se publica a partir de una de tus
  fotos (fase 5); no se suben fotos nuevas por otro camino.
- **Inicio**: dos pestañas, «Siguiendo» (lo de quien sigues, lo más nuevo primero) y «Todo» (lo de todo el
  servidor). Se cargan por páginas al bajar.
- **Me gusta** con doble clic en la foto (con corazón animado) o con el botón; quitarlo. Contador.
- **Comentarios**: lista por páginas, escribir, borrar los tuyos; quien publica puede borrar cualquier comentario de
  su publicación.
- **Perfiles**: nombre, cuántas publicaciones, seguidores y seguidos, y la cuadrícula de sus publicaciones. Seguir y
  dejar de seguir. Una frase de presentación editable en tu perfil.
- **Buscar** jugadores por nombre (los que tienen perfil).
- **Avisos**: alguien te sigue, le gusta o comenta tu publicación; número en el icono y lista de avisos dentro de la
  app (agrupados: «A Ana y 3 más les gusta tu foto»). Sonido y cartel como los chats, pero sin inundar (como mucho
  uno cada pocos segundos).
- **Borrar** tus publicaciones.

## Reglas

- El servidor decide: textos validados (pie de foto 200, comentario 150, presentación 80; mismas reglas de caracteres
  que los chats), topes por segundo (publicar, comentar, dar me gusta, seguir), y que solo puedas publicar fotos tuyas.
- **Las fotos publicadas las puede ver cualquiera con móvil** (es público): la puerta de permisos de las fotos
  (`Fotos.puedeVer`) se amplía para las fotos publicadas. Borrar la publicación las vuelve privadas otra vez; borrar
  la foto de la galería borra también sus publicaciones (avisándolo al borrar).
- **Vanish** (como la agenda: para quien no puede verle, un admin en vanish es uno más que no está conectado): sale en
  la búsqueda y se le puede seguir (ocultarle le delataría); los avisos que provoca se apuntan sin cartel ni sonido para
  quien no puede verle; lo que publique él es acción suya.
- Datos en su propio archivo (`data/nova3_minegram.dat`) con versión, conservando lo desconocido, por `ArchivoSeguro`,
  y escritos a disco por tandas (no en cada acción, no en el hilo del servidor).
- Puerta para los admins (moderación, en otra entrega): borrar una publicación o un comentario de cualquiera y ver
  quién ha dado me gusta, desde el servidor.

## Qué no entra

- Historias, mensajes directos (ya están los chats), etiquetar a gente, vídeos (fase 5b).

## Lo que sería un fracaso

- Ver o publicar fotos privadas de otros. Inundar a alguien de avisos. Que una publicación con muchos comentarios o me
  gusta haga tirones o paquetes enormes.
