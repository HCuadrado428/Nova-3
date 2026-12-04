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

La alarma y el fondo se guardan en el servidor (`data/nova3_movil.dat`, dentro del mundo). El resto de apps (chats,
banco, cámara, Minegram, mapa y llamadas) irán llegando.

## Configuración

Todo está en **`config/nova3-servidor.toml`**, en la carpeta del servidor. Cada opción lleva encima un comentario en
español que explica qué hace. Hay un interruptor por cada app del móvil (`movil.<app>.activa`) y el alcance de la
linterna (`movil.linterna.alcance`). Los cambios se aplican al reiniciar. Si borras una línea, vuelve con su valor por
defecto; un valor que no vale también vuelve al de defecto y se avisa en el registro.

## Compilar desde el código

```bash
./gradlew clean build runGametest
```

El `.jar` queda en `build/libs/`. Hace falta un JDK 25 para ejecutar Gradle (el mod se compila para Java 17).
