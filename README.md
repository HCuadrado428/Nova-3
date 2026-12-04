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
| **Chats** | Mensajes entre dos y grupos (crearlos, salirse y, quien lo creó, añadir y quitar gente). Avisa con sonido, un cartel y el número de sin leer en el icono |

La alarma y el fondo se guardan en el servidor (`data/nova3_movil.dat`, dentro del mundo). El resto de apps (banco,
cámara, Minegram, mapa y llamadas) irán llegando.

Los chats y la agenda se guardan también en el servidor, en su propio archivo (`data/nova3_chats.dat`). Quien no lleva
móvil no sale en la agenda; quien sale del servidor con el móvil encima sigue saliendo como «desconectado» y se le
pueden dejar mensajes. Si la otra persona de un chat se queda sin móvil, el chat se pone en gris y no se le puede
escribir hasta que lo recupere. Si alguno de estos archivos no se pudiera leer al arrancar, se guarda una copia al lado
(`.roto-<fecha>`) antes de empezar de cero.

## Configuración

Todo está en **`config/nova3-servidor.toml`**, en la carpeta del servidor. Cada opción lleva encima un comentario en
español que explica qué hace. Hay un interruptor por cada app del móvil (`movil.<app>.activa`) y el alcance de la
linterna (`movil.linterna.alcance`). Los chats tienen sus límites: largo de un mensaje (`movil.chats.mensaje_largo`, 256),
mensajes guardados por chat (`movil.chats.mensajes_por_chat`, 500; los más viejos se van borrando), gente por grupo
(`movil.chats.gente_por_grupo`, 16) y grupos por jugador (`movil.chats.grupos_por_jugador`, 20). Los cambios se aplican al reiniciar. Si borras una línea, vuelve con su valor por
defecto; un valor que no vale también vuelve al de defecto y se avisa en el registro.

## Compilar desde el código

```bash
./gradlew clean build runGametest
```

El `.jar` queda en `build/libs/`. Hace falta un JDK 25 para ejecutar Gradle (el mod se compila para Java 17).
