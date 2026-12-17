# Alacena

Caso 6 de **Informe 2 Widgets**. Inventario nativo para Android, escrito en Java y XML. Incluye un catálogo editable, entradas y salidas, historial y un widget para ajustar una unidad desde el escritorio.

## Probar la app

1. Abre **Inventario**. Los productos con cantidad igual o menor a su mínimo aparecen primero. Las existencias iniciales de ejemplo son café, vasos y filtros.
2. Crea un producto con **Nuevo producto**. Toca cualquier fila para editar su nombre o mínimo y registrar cantidades mediante **Registrar entrada** o **Registrar salida**.
3. En el detalle, pulsa **Mostrar en el widget** para elegir el producto. En la cabecera del inventario, usa **Widget** y confirma **Añadir widget**. También puedes añadir **Alacena** desde el menú de widgets de Android.
4. Pulsa **+** y **−** en el widget. En **Movimientos** aparecen la fecha, la cantidad, el saldo después del cambio y el origen. Se rechazan las salidas por encima del saldo disponible.

El catálogo, los movimientos y la selección del widget se guardan juntos en `SharedPreferences`. Si ya estaba instalada la versión de un solo producto, se conserva su última cantidad de café.

## Ejecutar desde VS Code

Necesitas JDK 17 o posterior, el SDK Android 36 y un dispositivo con Android 8.1 o superior.

Con el emulador encendido, ejecuta desde esta carpeta:

```powershell
.\gradlew.bat :app:assembleDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n edu.espe.alacena/.view.MainActivity
```

## Organización del código

- `model`: productos, límites de existencias y movimientos.
- `data`: almacenamiento, validación y actualizaciones compartidas.
- `view`: catálogo, detalle de producto, formularios e historial.
- `widget`: `AppWidgetProvider`, `RemoteViews`, `PendingIntent` y `AppWidgetManager`.
# ControlAsistencia
