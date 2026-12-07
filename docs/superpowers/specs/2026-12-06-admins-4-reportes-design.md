# Admins 4 — Reportes (móvil → panel) — diseño

## Por qué
La moderación ya está en el panel, pero los admins solo se enteran de un problema si están mirando. Un jugador debe
poder pedir ayuda o reportar a alguien desde el móvil, y los admins atenderlo desde el panel, con respuesta de vuelta.
Idea mía para seguir mejorando (el dueño pidió «no pares, mejora más cosas»).

## Qué entra
- **App «Ayuda»** en el móvil (apps enchufables):
  - Nuevo reporte: tipo (reportar a un jugador, bug, pregunta, otro), a quién (de la agenda o escrito; opcional),
    texto (máx. 300), adjuntar **una foto de su galería** opcional (la foto queda visible para los admins que lo
    atiendan, apuntado en lecturas) y la **posición y dimensión** se guardan solas.
  - Mis reportes: estado (abierto, atendiendo, cerrado), la respuesta del admin y quién lo atendió (o «el staff» si
    estaba en vanish).
  - Topes: 3 abiertos a la vez por jugador, 1 cada 60 s, 10 al día (configurables).
- **Sección «Reportes»** del panel (se puede dar por rango):
  - Lista con filtros (abiertos/míos/cerrados), quién, de quién, cuándo, tipo; contador de abiertos en la pestaña.
  - Al abrir uno: texto, foto, posición; botones: **Atender** (se lo queda), **Ir allí**, **Ir al jugador**,
    **Moderar a…** (abre la sección Moderar con ese jugador, si el admin la tiene), **Responder y cerrar** (texto
    máx. 300), **Reabrir**.
  - Aviso a los admins conectados con la sección al llegar uno (mensaje en el chat solo para ellos, clicable para abrir
    el panel en ese reporte, y sonido). Los admins en vanish también lo reciben.
- Al cerrar, el jugador recibe aviso en el móvil con la respuesta.
- Todo apuntado en el registro de moderación (`DatosModeracion`) con autor.
- Datos: `data/nova3_reportes.dat` (por tandas, versión, conservar lo desconocido, `ArchivoSeguro`, tope de cerrados
  guardados configurable, p. ej. 1000).

## Normas
- Panel: `Secciones.registrar`, acciones con `PanelRed.alRecibir`, widgets de vanilla, `Panel.sincronizar` solo con el
  resumen (contador), lo demás bajo `pedir_…`. Móvil: `Apps.registrar`, `MovilRed.alRecibir`, validar todo.
- Silenciados sí pueden reportar (es su vía para quejarse), con los mismos topes. Sin móvil (retenido por moderación),
  no (pero sí un comando `/ayuda <texto>` que crea el mismo reporte, para que siempre haya una vía).
- Un reporte contra un admin solo lo ven los op.
- Pruebas: GameTests de crear (topes, textos, foto ajena rechazada), permisos de la sección, reporte contra admin solo
  para op, atender/cerrar/reabrir, respuesta al móvil, `/ayuda`. Capturas: app (nuevo y mis reportes), panel (lista,
  detalle con foto), aviso en el chat del admin, respuesta en el móvil.

## Fracaso
- Que se pueda inundar a los admins de reportes.
- Que un jugador vea reportes de otros o fotos ajenas.
- Que un reporte contra un admin lo vea ese admin sin ser op.

## Tras la revisión independiente
- Crear un reporte va solo al registro del servidor (`[Reportes] ...`) y a `nova3_reportes.dat`: no a la cola de
  acciones de moderación. Lo que hacen los admins (atender, ir allí, ir al jugador, cerrar, reabrir, ver la foto), sí.
- El reportado nunca ve, atiende ni recibe el aviso de un reporte contra él, aunque sea op. Si nadie conectado puede
  verlo, espera y el registro del servidor lo dice.
- Avisos: como mucho `reportes.avisos_por_minuto` (6) entre todos; el resto, en un «N reportes nuevos». Como mucho
  `reportes.abiertos_total` (200) sin cerrar entre todos.
- La foto que el autor borra de su galería con el reporte sin cerrar se conserva (`Fotos.conservarAlBorrar`) hasta
  cerrarlo. Su lectura se apunta siempre con «(reporte #n)» y el cliente la vuelve a pedir al abrir el reporte.
- El panel enseña la cabecera, el texto y la respuesta en una zona que se desplaza con la rueda (`PanelUi.Lista`).
- «Atender» el de otro admin pide confirmación y le avisa. El tope de cerrados quita por fecha de cierre.
