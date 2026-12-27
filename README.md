# Sinapsis Launcher

Un launcher para Android con la distribución de siempre y transiciones hechas con luz, foco y profundidad, dibujadas en la GPU. Gratis, sin publicidad y sin permiso de Internet.

*An Android home screen with a familiar layout and GPU-drawn transitions built from light, focus and depth. Free, no ads, no Internet permission. The interface is in Spanish.*

<p>
  <img src="docs/play/1-inicio.jpg" width="24%" alt="Pantalla de inicio con el fondo Aura">
  <img src="docs/play/2-borde-gota.jpg" width="24%" alt="Las apps se estiran como gotas al llegar al borde del cajón">
  <img src="docs/play/3-entre-paginas.jpg" width="24%" alt="Un frente de luz pasa de una página a la otra">
  <img src="docs/play/5-abrir-sinapsis.jpg" width="24%" alt="Un impulso de luz enciende las apps al abrir el cajón">
</p>

## Qué se puede elegir

| | Opciones |
|---|---|
| **Entre páginas** | Flujo, Foco, Brote, Onda, Marea o el deslizamiento clásico |
| **Al abrir y cerrar el cajón** | Marea, Brote, Foco, Sinapsis, Corriente, Variar o el clásico |
| **Bordes del cajón** | Umbral, Gota, Embudo, Polvo, Sinapsis, Niebla, Variar o ninguno; arriba y abajo por separado |
| **Material de los íconos** | Plano, Neural, Vidrio o Energía |
| **Forma de los íconos** | Nueve formas, íconos temáticos y packs de íconos |
| **Fondo** | El del sistema, con o sin profundidad; una foto; o dos fondos animados |
| **Partículas** | Hasta 60.000, simuladas con compute shaders; reaccionan al dedo |

También tiene carpetas, widgets, puntos de notificación, gestos, apps sugeridas y "Deshacer" al quitar un ícono. Casi todo se ve en una vista previa animada mientras lo elegís.

## Requisitos

- Android 13 (API 33) o posterior
- Procesador ARM de 64 bits
- OpenGL ES 3.1

Se diseñó y se probó para un Pixel 10 Pro XL con Android 17. También pasó las pruebas en emuladores con Android 13, 16 y 17, salvo las partículas, que el emulador no admite. En otros teléfonos puede andar, pero no está probado.

Los efectos son los mismos en todas las versiones. El desenfoque del fondo depende del teléfono: si no lo admite o lo apaga para ahorrar batería, los paneles se ven casi opacos.

## Instalarlo

Por ahora hay que compilarlo. Hace falta el SDK de Android 37.1 y JDK 17 o posterior:

```bash
git clone https://github.com/damireyes/sinapsis-launcher.git
cd sinapsis-launcher
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Después, elegilo como app de inicio en Ajustes → Apps → Apps predeterminadas. Las opciones están en la app **Sinapsis**, o manteniendo apretado un lugar vacío del inicio.

Si no tenés la variable `ANDROID_HOME`, creá un archivo `local.properties` con `sdk.dir=/ruta/a/tu/sdk`.

## Privacidad

La app no declara el permiso de Internet, así que no puede enviar nada por su cuenta. El detalle está en la [política de privacidad](PRIVACIDAD.md). Lo que usa, y para qué:

| Permiso | Para qué |
|---|---|
| Ver las apps que se pueden abrir | Mostrarlas en el inicio y en el cajón |
| Pedir desinstalaciones | La opción "Desinstalar"; siempre confirma Android |
| Abrir el panel de notificaciones | El gesto de deslizar hacia abajo |
| Vibrar | Respuesta al tacto |
| Acceso a notificaciones (opcional) | Los puntos sobre los íconos |

## Cómo está hecho

Kotlin y Jetpack Compose. Los íconos y los efectos son shaders AGSL; los fondos animados y las partículas, OpenGL ES.

| Carpeta | Contenido |
|---|---|
| `fx/` | Transiciones, bordes, íconos y cámara |
| `gl/` | Fondos animados y partículas |
| `ui/` | Inicio, cajón, carpetas, widgets y gestos |
| `settings/` | Ajustes y vista previa |
| `data/` | Preferencias, apps e íconos |
| `system/` | Fondo del sistema, regreso desde las apps y servicios |

## Aviso

Es un proyecto independiente: Google no lo hizo ni lo respalda. Pixel, Android y Google son marcas de Google LLC. Los íconos de otras apps que aparecen en las capturas pertenecen a sus dueños.

## Licencia

[MIT](LICENSE). Podés usarlo, modificarlo y compartirlo, siempre que conserves el aviso de autoría.
