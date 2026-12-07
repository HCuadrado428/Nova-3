# Fase 8 — Llamadas y videollamadas — diseño

## Por qué
En Miscelánea las videollamadas fallaban (cámara negra, calidad horrible, tirones). El dueño usa **Simple Voice Chat**
(SVC) en el servidor y me dejó elegir versión: se compila contra la **API de SVC** (`de.maxhenkel.voicechat:voicechat-api`,
`compileOnly`, repo `https://maven.maxhenkel.de/repository/public`; comprueba la última 2.5.x/2.6.x de la API que exista
allí antes de fijarla) y se recomienda instalar la última de 1.20.1 (2.6.x). **SVC es opcional**: sin él el mod arranca,
y la app de llamadas avisa de que hace falta el chat de voz (o deja solo videollamada sin sonido, decide y dilo).
La integración va por el punto de entrada de SVC (`"voicechat"` en `fabric.mod.json`, clase que implementa
`VoicechatPlugin`), cargada solo si SVC está.

## Qué entra
- **App «Teléfono»** (apps enchufables, `CLAUDE.md`): llamar a un contacto de la agenda (solo quien tiene móvil),
  historial de llamadas (perdidas, hechas, recibidas), y botón de llamada/videollamada en la cabecera de un chat.
- **Llamar**: suena en el móvil del otro (sonido propio del mod y aviso en pantalla aunque no tenga el móvil abierto,
  con tecla para coger/colgar sin abrirlo). 30 s sin respuesta → perdida (se apunta en el historial y en el chat).
  Ocupado si ya está en otra llamada. No se puede llamar a un admin en vanish salvo que él tenga chat contigo (mismas
  reglas que `Chats.permisoAbrir`); quien está silenciado o sin móvil (moderación) no puede llamar ni recibir.
- **Voz**: en llamada, lo que dice uno le llega al otro **a cualquier distancia y dimensión**, como sonido estático
  (sin posición), además del chat de proximidad normal de SVC. Patrón de la API: escuchar `MicrophonePacketEvent` del
  que habla y reenviar con `sendStaticSoundPacketTo` a la conexión del otro. Llamadas de grupo (chat de grupo del móvil):
  hasta 6, reenvío a todos los del grupo en llamada. Silenciar mi micro desde la app.
- **Videollamada**:
  - **Cámara delantera (por defecto)**: el móvil del otro dibuja **en local** el modelo del que habla (su piel, cabeza y
    gestos), encuadrado como un selfie, con el fondo de su cielo/bioma aproximado. El servidor solo manda giro de cabeza,
    si habla (para mover la boca/indicador) y lo que lleva en la cabeza, unas veces por segundo. Cero vídeo por la red:
    nítido y sin tirones. Si el otro jugador está cargado en mi mundo, usar su entidad; si no, un modelo con su piel.
  - **Cámara trasera**: vídeo de verdad de lo que ve su cámara, con la misma captura sin tirones de los vídeos
  (`GrabadoraCliente`: blit reducido + PBO + JPEG en otro hilo), a ~8 fps y 160×213 a 240×320 según ancho de banda,
  por la red del mod con tope de bytes por segundo y por servidor; el servidor solo reenvía a quien está en esa llamada.
  Si se pierde un fotograma, se enseña el último (nunca negro).
  - Mi propia imagen pequeña en una esquina; botones: colgar, micro, cambiar cámara, pantalla completa del móvil.
- **Configuración** (`movil.llamadas.*`): activa, máximo por grupo, kbps de vídeo por llamada y total, segundos de tono.

## Normas
- El servidor decide quién está en llamada con quién; el cliente solo pide. Validar todo (ids, tamaños de fotograma,
  frecuencia). Nada de audio ni vídeo a quien no está en la llamada. Al desconectarse, morir no corta; salir del
  servidor, perder el móvil o que se lo retenga la moderación, sí.
- Moderación: se apunta en `[Moderación]` solo quién llamó a quién y cuánto duró (nunca el contenido).
- Vanish y moderación como arriba.
- Pruebas: GameTests de llamar/coger/colgar/ocupado/perdida/permisos/vanish/silencio/sin móvil/reenvío de fotogramas
  solo a la llamada/tope de bytes. El reenvío de audio de SVC no se puede probar en CI: haz la lógica de «a quién
  reenvío» pura y pruébala; el enganche a SVC, fino. Capturas: llamada entrante, en llamada, videollamada delantera
  (con un jugador falso) y trasera, historial.

## Fracaso
- Cámara negra, tirones o calidad de Miscelánea.
- Que alguien oiga o vea una llamada en la que no está.
- Que el mod no arranque sin SVC.
