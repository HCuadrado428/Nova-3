# Nova 3 · Fase 7: ubicación y mapa con GPS

Fecha: 2026-12-04 · Estado: el dueño pidió seguir («Dale»). Propuestas de quien lo construye a partir de cómo era en
Miscelánea: «Ubicación: compartir dónde estás en tiempo real durante 15, 30 o 60 minutos» y «Mapa y GPS: mapa de lo
explorado, puntos guardados, amigos que comparten ubicación y una flecha de navegación en el HUD». Se pueden cambiar.

## Qué entra

1. **App Mapa**: un mapa de lo que **tú** has explorado, visto desde arriba, que se va llenando mientras juegas, por
   dimensión. Arrastrar para mover, rueda para acercar o alejar, botón para volver a tu posición. Tu flecha en el
   centro con hacia dónde miras. Coordenadas de lo que tocas.
   - Se guarda en el cliente (en la carpeta del juego, por servidor y dimensión), como en Miscelánea: no carga el
     servidor ni la red. Se dibuja con colores del mapa del juego (`MapColor`) y relieve suave, por regiones, sin
     tirones (el trabajo de leer el mundo, poco a poco y fuera de los tics pesados; las texturas por trozos).
   - En el Nether, como mucho lo que hay bajo el techo de roca (o el mapa dice «sin señal»); en el End, normal.
2. **Puntos guardados**: guardar el sitio donde estás o uno tocado en el mapa, con nombre y color; verlos en el mapa;
   borrarlos. Se guardan en el servidor (te siguen de un PC a otro), con tope.
3. **Compartir ubicación** con contactos de tu agenda durante 15, 30 o 60 minutos (o hasta que lo pares). Quien la
   recibe ve tu punto en su mapa, en directo mientras estés conectado y con móvil, y la última posición conocida si
   no. Se puede parar en cualquier momento y caduca sola. Aviso al que la recibe (como los chats). Se puede compartir
   desde el chat con esa persona o desde el mapa.
4. **GPS**: elegir un punto (tuyo o la ubicación de un amigo) como destino; mientras, una flecha en el HUD apunta
   hacia él con la distancia, y desaparece al llegar (a menos de 5 bloques) o al quitarlo. Solo en la misma dimensión
   (si no, la flecha dice en qué dimensión está).
5. **Configuración**: interruptor de la app, tope de puntos, cada cuánto se manda la posición compartida, y si se
   puede compartir ubicación (por si el dueño no la quiere en el servidor).

## Reglas

- El servidor decide quién ve la ubicación de quién: solo quien la ha recibido, mientras dure y no se haya parado. La
  posición la manda el servidor (la que tiene de verdad), no la que diga el cliente. Topes de ritmo.
- **Vanish**: un admin en vanish no manda su posición en directo a nadie que no pueda verle (para los demás, se queda
  en la última posición de antes de entrar en vanish, como si estuviera desconectado). Prueba de ello.
- El mapa de lo explorado solo enseña lo que tu cliente ha cargado de verdad: no es un radar ni revela nada que no
  hayas visto.
- Datos del servidor en su propio archivo (`data/nova3_mapa.dat`), con versión, conservando lo desconocido, por
  `ArchivoSeguro`, escritos por tandas.

## Qué no entra

- Ver en el mapa a jugadores que no te comparten la ubicación, mapas de otros, mapas en la pared, marcadores
  compartidos con todo el servidor.

## Lo que sería un fracaso

- Saber dónde está alguien que no te lo ha compartido, o un admin en vanish.
- Tirones al jugar por ir llenando el mapa, o un mapa que se come la memoria.
