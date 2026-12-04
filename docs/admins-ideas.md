# Herramientas para admins: ideas apuntadas

Aquí se va apuntando lo que el dueño pide para los admins, tal como lo dice, hasta que toque su ronda de diseño.
No es un diseño: es la lista de la que se partirá.

## Lo que ha dicho el dueño

_(todavía nada)_

## Lo que ya queda preparado en el código

- `Config.SERVIDOR.fijar(clave, valor)`: cambiar una opción en caliente (para un futuro `/nova config`).
- Los datos del móvil están en el servidor, por jugador y por app (`DatosMovil`): un admin podrá verlos y cambiarlos.
- Los chats (fase 3) se guardan en el servidor con quién y cuándo: un admin podrá leerlos.
- Interruptor por app en `config/nova3-servidor.toml`.
