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

## Compilar desde el código

```bash
./gradlew clean build runGametest
```

El `.jar` queda en `build/libs/`. Hace falta un JDK 25 para ejecutar Gradle (el mod se compila para Java 17).
