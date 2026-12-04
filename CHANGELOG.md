# Cambios

## 0.1.0 (en curso)

- **Primera versión de Nova 3**, para Fabric y Minecraft 1.20.1. Hace falta en el servidor y en todos los clientes, junto con Fabric API.
- **Peluches del staff** (pestaña «Nova 3» del creativo): Doug, Nikki, Aaron, Nova, Yayi, Cloud y Kyo, traídos de Miscelánea y con el mismo manejo.
  - Colocado mira hacia ti, en 16 direcciones.
  - **Clic derecho** lo aprieta y chilla, cada uno con su tono. Si abusas se cansa y le baja el tono hasta desinflarse; descansa solo con el tiempo.
  - **Agachado + clic derecho** lo abrazas: sale un corazón, te da un poco de regeneración y el peluche descansa del todo.
  - **Con él en la mano y mirando al aire**, clic derecho lo lanza: rebota, chilla, no hace daño a nadie y se queda en el suelo para recogerlo. Agachado te lo pones de gorro.
  - **Si lo llevas encima** (en el inventario, en la cabeza o, ahora también, en la mano secundaria), los fantasmas te dejan en paz.
  - No tienen receta: se sacan del creativo. Al romperlos se recuperan.
  - Arreglos respecto a Miscelánea: un peluche cansado descansa siempre, también si lo mueve un pistón (antes podía quedarse con la voz grave para siempre); y si al lanzarlo cae encima de alguien que no se mueve, da unos botes y se queda en el suelo (antes podía quedarse botando y chillando sobre su cabeza medio minuto). Los logros de los peluches no se han traído.
- **El móvil** (pestaña «Nova 3»; receta: 6 lingotes de cobre, un panel de cristal, redstone y un fragmento de amatista, como en Miscelánea). Está rehecho desde cero.
  - Se abre con **clic derecho** con él en la mano o con su tecla (**B**, se cambia en Controles → Nova 3) si lo llevas en el inventario. Clic derecho o Escape dentro del móvil vuelve atrás; la barra de abajo vuelve al inicio.
  - **La carcasa se tiñe**: un móvil y un tinte en la mesa de crafteo. Se puede volver a teñir las veces que quieras.
  - **Pantalla de inicio** con la hora del juego, el día, la luna y el tiempo que hace.
  - **Reloj**: la hora y una **alarma** a la hora del juego que quieras. Suena de verdad: la oye también quien esté a tu lado. Solo suena si llevas el móvil encima.
  - **Linterna**: alumbra el mundo de verdad allá donde miras, y lo ve todo el mundo. Se apaga sola si te quedas sin móvil, mueres o sales.
  - **Ajustes**: cuatro fondos de pantalla.
  - La alarma y el fondo se guardan **en el servidor**: te siguen de un ordenador a otro.
- **Panel de admins** (tecla **N**, se cambia en Controles → Nova 3). Una pantalla para no escribir comandos. Solo se abre si eres op o tienes un rango que te dé alguna sección; a los demás la tecla no les hace nada. Todo lo que se pide desde el panel lo comprueba el servidor: mandando paquetes a mano nadie puede darse un rango, entrar en vanish ni cambiar la hora.
  - **Jugadores**: los conectados con su rango; eliges uno y le das o le quitas el rango. Un jugador tiene como mucho un rango.
  - **Rangos**: crear, renombrar y borrar rangos (hasta 32). Cada rango tiene nombre, **etiqueta**, color (los 16 del chat) y las secciones del panel que puede usar quien lo tenga. Al borrar un rango, quienes lo tenían se quedan sin rango. Solo los op gestionan rangos: un rango no puede dar las secciones Jugadores ni Rangos.
  - **La etiqueta** sale delante del nombre en el chat, en el tabulador y encima de la cabeza. No usa los equipos del marcador: si el servidor tiene equipos, siguen funcionando igual.
  - **Vanish**: un interruptor para ti. No sales en el tabulador, no se ve tu nombre encima, no se anuncia cuando entras ni cuando sales, no cuentas en la lista de servidores ni en `/list`, tu nombre no se propone al completar con el tabulador y tus muertes y logros no salen en el chat. **Se te sigue viendo en el mundo.** Los op y quien tenga un rango con la sección Vanish sí te ven, marcado con «(vanish)», y reciben en gris tu entrada y tu salida. Se guarda: si sales en vanish, vuelves en vanish. Quien pierde el permiso deja de estar en vanish.
  - **Mundo**: botones de hora (amanecer, mediodía, atardecer, medianoche) y de clima (despejado, lluvia, tormenta). La hora salta a la próxima vez que toque, sin reiniciar la cuenta de días.
  - Rangos y vanish se guardan en el servidor (`data/nova3_rangos.dat`, dentro del mundo). En `config/nova3-servidor.toml` hay un interruptor por sección (`panel.<sección>.activa`).
- **Configuración del servidor** en `config/nova3-servidor.toml`: un interruptor por cada app del móvil y el alcance de la linterna, cada opción con su explicación en español. Se aplica al reiniciar.
- **Agenda del móvil**: sale sola. Aparece todo el que lleva un móvil en el inventario, sin números ni agregarse. Quien sale del servidor con el móvil encima sigue en la agenda como «desconectado»; quien lo suelta o lo pierde, desaparece. Tocar a alguien abre su chat.
- **Chats del móvil**: mensajes entre dos y **grupos**.
  - Escribes, Intro y enviado. Los mensajes salen en burbujas con su hora; en los grupos, con el nombre de quien escribe. Los mensajes antiguos se cargan tocando «Mensajes anteriores».
  - A quien está desconectado (y llevaba móvil) se le pueden dejar mensajes: los ve al volver.
  - Si la otra persona se queda sin móvil, el chat no se borra: se pone **en gris** y no se le puede escribir hasta que tenga uno otra vez.
  - **Grupos**: con el **+** de la lista de chats → «Nuevo grupo», le pones nombre y eliges gente de la agenda. Cualquiera puede salirse; quien lo creó puede añadir y quitar gente (si se sale, el grupo pasa a quien más tiempo lleve).
  - **Avisos**: el icono de Chats enseña cuántos mensajes tienes sin leer, y al llegar uno suena y sale un cartel arriba en la pantalla. Solo si llevas el móvil encima.
  - Todo se guarda **en el servidor**, en un archivo aparte (`data/nova3_chats.dat`). Solo texto por ahora: las fotos llegarán con la cámara.
  - En la configuración del servidor: largo de un mensaje (256), mensajes guardados por chat (500, se borran los más viejos), gente por grupo (16) y grupos por jugador (20).
