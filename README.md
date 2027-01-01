# Vinilos

Mod de Fabric para Minecraft 1.20.1: tus vinilos de verdad dentro del juego, en un tocadiscos
donde escuchar el disco entero o una canción concreta.

## Instalar

1. Necesitas Fabric Loader y [Fabric API](https://modrinth.com/mod/fabric-api) para 1.20.1.
2. Descarga `vinilos-1.0.0.jar` de la rama [`compilado`](../../tree/compilado) y ponlo en la carpeta `mods`.
3. Abre el juego una vez: se crea la carpeta `vinilos` junto a `mods`.

## Poner tu música

Cada carpeta dentro de `vinilos` es un disco. Mete las canciones (MP3, FLAC, OGG o WAV) y la portada:

```
vinilos/
  material_defectuoso/
    disco.json            (ya viene hecho)
    portada.jpg
    01 - Desarraigo.mp3
    02 - Mi espíritu imperecedero.mp3
```

Para añadir otro disco, crea otra carpeta. Con `/vinilos recargar` el juego ve los cambios sin reiniciar.
No subas tu música a este repositorio: es público.

## Jugar

- **Tocadiscos:** lingote de hierro arriba a la derecha, caja de música en el centro con madera a los lados,
  y abajo madera, redstone, madera.
- **Vinilos:** los sueltan los creepers. Siempre si los mata un esqueleto y un 5 % de las veces si los matas tú
  (se cambia en `config/vinilos.json`). En creativo están en la pestaña «Mis vinilos».

## Compilar

GitHub lo compila y lo prueba en cada cambio. En tu PC, con Java 17: `gradlew build -x test`, y el jar sale en `build/libs`.

Texturas y librerías de terceros: [CREDITOS.md](CREDITOS.md).
