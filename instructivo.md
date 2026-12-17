# Instructivo Técnico del Proyecto: Alacena (`ControlInventario`)

> **Nota de alcance:** Este documento describe íntegramente el código fuente real encontrado en la carpeta `control_inventario`, correspondiente a la aplicación Android nativa **Alacena** (`edu.espe.alacena`), diseñada para el **control de inventario y gestión mediante widget de escritorio**.

---

## 1. Descripción General del Proyecto

**Alacena** es una aplicación móvil nativa para Android escrita en **Java 17** y **XML**, sin dependencias externas de terceros (utiliza únicamente APIs estándar del SDK de Android y `org.json`). Su objetivo es administrar existencias de productos mediante:

- Un **catálogo editable** con búsqueda en tiempo real, filtros por estado de stock y ordenamiento automático por prioridad de reposición.
- **Gestión de categorías** personalizables con validaciones de integridad.
- **Registro de entradas y salidas** (ajustes rápidos de `−5`, `−1`, `+1`, `+5` o cantidades personalizadas con nota opcional).
- **Historial cronológico de movimientos** agrupado por fecha, con saldo resultante y trazabilidad del origen (`Manual`, `Ajuste`, `Saldo inicial`, `Widget`, etc.).
- Un **Widget interactivo en el escritorio de Android** (`AppWidgetProvider`) que permite visualizar el estado del producto seleccionado, cambiar de producto (`‹` / `›`), ajustar unidades (`−1`, `+1`, `+5`) y abrir el detalle directamente en la aplicación.

### Ficha técnica de configuración

| Parámetro | Valor | Archivo fuente |
| :--- | :--- | :--- |
| Nombre del proyecto Gradle | `ControlInventario` | `settings.gradle.kts` |
| Nombre de la aplicación | `Alacena` | `app/src/main/res/values/strings.xml` |
| `namespace` / `applicationId` | `edu.espe.alacena` | `app/build.gradle.kts` |
| `compileSdk` / `targetSdk` | `36` | `app/build.gradle.kts` |
| `minSdk` | `27` (Android 8.1 Oreo o superior) | `app/build.gradle.kts` |
| Versión de Java | `JavaVersion.VERSION_17` | `app/build.gradle.kts` |
| Android Gradle Plugin | `9.1.0` | `app/build.gradle.kts` |
| Gradle Wrapper | `9.3.1` | `gradle/wrapper/gradle-wrapper.properties` |
| Persistencia | `SharedPreferences` + JSON nativo (`org.json`) | `InventoryStore.java` |

---

## 2. Estructura de Carpetas y Archivos

```text
control_inventario/
├── README.md
├── settings.gradle.kts                  # Nombre del proyecto ("ControlInventario") y módulo :app
├── gradlew / gradlew.bat                # Scripts del wrapper de Gradle
├── gradle/wrapper/
│   └── gradle-wrapper.properties        # Distribución Gradle 9.3.1
└── app/
    ├── build.gradle.kts                 # Configuración Android, SDKs y Java 17
    └── src/main/
        ├── AndroidManifest.xml          # Registro de MainActivity y receptor InventoryWidget
        ├── java/edu/espe/alacena/
        │   ├── model/
        │   │   ├── Inventory.java       # Modelo inmutable de producto y lógica de stock
        │   │   └── Movement.java        # Modelo inmutable de movimiento en historial
        │   ├── data/
        │   │   └── InventoryStore.java  # Repositorio, validaciones y serialización JSON
        │   ├── view/
        │   │   └── MainActivity.java    # Interfaz principal, catálogo, detalle, historial y diálogos
        │   └── widget/
        │       └── InventoryWidget.java # Proveedor del widget de escritorio (AppWidgetProvider)
        └── res/
            ├── layout/
            │   ├── activity_main.xml    # Contenedor base: ScrollView + footer fijo
            │   └── widget_inventory.xml # Diseño visual del widget de escritorio
            ├── xml/
            │   └── inventory_widget_info.xml # Metadatos de tamaño y redimensión del widget
            ├── values/
            │   ├── colors.xml           # Paleta modo claro (regla 70/20/10)
            │   ├── themes.xml           # Tema Theme.Alacena y estilo Alacena.Action
            │   ├── dimens.xml           # Dimensión screen_gutter (24dp)
            │   └── strings.xml          # Textos de app y vista previa del widget
            ├── values-night/
            │   ├── colors.xml           # Paleta modo oscuro para contraste nocturno
            │   └── themes.xml           # Tema oscuro (Theme.Material.NoActionBar)
            ├── values-sw600dp/
            │   └── dimens.xml           # Margen ampliado (96dp) para tablets
            ├── color/
            │   ├── action_text.xml      # Selector de color de texto para botones principales
            │   └── secondary_action_text.xml # Selector de color para botones secundarios
            └── drawable/                # Iconos vectoriales, fondos con ripple y barras de progreso
```

---

## 3. Arquitectura y Flujo de Datos

El proyecto sigue una **arquitectura por capas tipo MVC ligero**, desacoplando los modelos de negocio, la persistencia compartida y las dos superficies de interacción (`MainActivity` y `InventoryWidget`):

```mermaid
flowchart TD
    UI["MainActivity (Vista / Controlador)"]
    W["InventoryWidget (AppWidgetProvider)"]
    S["InventoryStore (Capa de Datos)"]
    SP[("SharedPreferences: 'inventory' / clave 'catalog_v4' (JSON)")]
    M["Modelos: Inventory y Movement"]

    UI -->|"Lee/escribe catálogo, categorías e historial"| S
    W -->|"Lee producto activo y ejecuta adjust() / cycleWidgetProduct()"| S
    S <-->|"Serializa y deserializa State"| SP
    S -->|"Crea y valida instancias inmutables"| M
    UI -->|"InventoryWidget.refreshAll()"| W
    SP -.->|"OnSharedPreferenceChangeListener -> render()"| UI
```

### Sincronización bidireccional App ↔ Widget

1. **De la App hacia el Widget:** Cada vez que `MainActivity` modifica una cantidad, edita/elimina un producto o selecciona otro producto para el widget, invoca `InventoryWidget.refreshAll(this)`. Esto obtiene los IDs activos mediante `AppWidgetManager` y reconstruye sus `RemoteViews`.
2. **Del Widget hacia la App:** Cuando el usuario pulsa `−1`, `+1`, `+5`, `‹` o `›` en el escritorio, `InventoryWidget.onReceive()` ejecuta la operación sobre `InventoryStore`, lo que actualiza `SharedPreferences` y luego llama a `refreshAll(context)`. Si `MainActivity` está en primer plano/iniciada (`onStart()`), su `SharedPreferences.OnSharedPreferenceChangeListener` detecta el cambio y vuelve a ejecutar `render(true, false)` automáticamente, manteniendo ambas pantallas sincronizadas.

---

## 4. Análisis Detallado por Capa y Clase

### 4.1 Capa de Modelo (`edu.espe.alacena.model`)

#### `Inventory.java`
Representa un producto del inventario de forma **inmutable** (`final class` con campos `public final`):

- **Constante de límite:** `MAXIMUM = 9999` (tope máximo de unidades por producto).
- **Atributos:**
  - `id` (`String`): identificador único (`"cafe"`, `"vasos"`, o un `UUID` generado al crear productos nuevos).
  - `name` (`String`): nombre del producto (1 a 48 caracteres).
  - `category` (`String`): nombre de la categoría asignada.
  - `quantity` (`int`): existencias actuales.
  - `minimum` (`int`): umbral de stock mínimo configurado.
- **Reglas de estado:**
  - `isOutOfStock()`: verdadero cuando `quantity == 0`. Etiqueta `"Agotado"`, símbolo `"✕"`.
  - `isLowStock()`: verdadero cuando `quantity > 0 && quantity <= minimum`. Etiqueta `"Bajo"`, símbolo `"▲"`.
  - `needsStock()`: verdadero cuando está agotado o en stock bajo.
  - Estado normal (cuando `quantity > minimum`): etiqueta `"Suficiente"`, símbolo `"✓"`.
- **Cálculo porcentual para la barra de progreso (`stockPercent()`):**
  - Si `quantity <= 0`, retorna `0`.
  - Define un objetivo de referencia `target = Math.max(minimum * 2, 10)` (el doble del mínimo, o al menos `10`).
  - Calcula `Math.round((quantity * 100f) / target)` y lo acota entre `4` y `100` para que la barra siempre muestre un tramo visible mientras haya al menos 1 unidad.
- **Ajuste inmutable (`adjust(int difference)`):**
  - Impide saldos negativos: si `difference < -quantity`, lanza `IllegalArgumentException("Solo hay " + quantity + " unidades disponibles.")`.
  - Impide superar el máximo: si `difference > MAXIMUM - quantity`, lanza `IllegalArgumentException("El máximo es " + MAXIMUM + " unidades.")`.
  - Devuelve una nueva instancia `new Inventory(id, name, category, quantity + difference, minimum)`.

#### `Movement.java`
Modelo inmutable para cada registro del historial de movimientos:

- `product` (`String`): nombre del producto en el momento del movimiento.
- `difference` (`int`): variación aplicada (positiva en entradas, negativa en salidas).
- `balance` (`int`): saldo total del producto después de aplicar el cambio.
- `time` (`long`): marca de tiempo en milisegundos (`System.currentTimeMillis()`).
- `source` (`String`): origen o nota del cambio (`"Saldo inicial"`, `"Ajuste"`, `"Manual"`, `"Widget"`, `"Widget (+5)"`, o la nota escrita por el usuario).

---

### 4.2 Capa de Datos (`edu.espe.alacena.data`)

#### `InventoryStore.java`
Centraliza la lectura, escritura, validación y reglas de negocio sobre `SharedPreferences` (archivo `"inventory"`, modo `Context.MODE_PRIVATE`, clave `"catalog_v4"`).

- **Inicialización (`buildDefaultState()`):**
  Si la clave `"catalog_v4"` no existe (o si el JSON se corrompe y falla el `parse`), crea un estado inicial con:
  - Categorías por defecto: `"Bebidas"`, `"Desechables"`, `"Insumos"`, `"General"`.
  - Productos de ejemplo (cubre los 3 estados visuales):
    1. `Café de altura` (`Bebidas`, `24` u., mín. `10`) — Suficiente y seleccionado inicialmente en el widget (`COFFEE_ID = "cafe"`).
    2. `Vasos térmicos 12oz` (`Desechables`, `8` u., mín. `12`) — Stock bajo.
    3. `Filtros V60` (`Insumos`, `36` u., mín. `10`) — Suficiente.
    4. `Leche de almendra` (`Bebidas`, `0` u., mín. `6`) — Agotado.
  - Registra movimientos `"Saldo inicial"` para los productos con cantidad inicial mayor a `0`.

- **Ordenamiento del catálogo (`products()`):**
  Ordena los productos en dos niveles:
  1. Por criticidad de stock: `0` = agotados (`isOutOfStock()`), `1` = stock bajo (`isLowStock()`), `2` = suficientes.
  2. Alfabéticamente por nombre sin distinguir mayúsculas/minúsculas (`String.CASE_INSENSITIVE_ORDER`).

- **Gestión de categorías:**
  - `categories()`: devuelve la lista ordenada alfabéticamente.
  - `addCategory(rawName)`: normaliza espacios múltiples (`normalizeSpaces`), exige longitud de `1` a `32` caracteres, valida mediante regex `HAS_ALNUM` (`.*[\\p{L}\\p{N}].*`) que contenga letras o números, y rechaza duplicados (case-insensitive).
  - `deleteCategory(categoryName)`: impide eliminar si solo queda 1 categoría o si algún producto la está usando actualmente.

- **Gestión de productos y movimientos:**
  - `addProduct(name, category, quantity, minimum)`: valida nombre único (`1`–`48` caracteres con alfanuméricos), `minimum` y `quantity` en rango `0..9999`, asigna un `UUID`, garantiza que la categoría exista (`ensureCategory`) y registra `"Saldo inicial"` si `quantity > 0`.
  - `editProduct(id, name, category, minimum)`: actualiza nombre, categoría y mínimo conservando la cantidad actual; si no hubo cambios reales, evita reescribir en disco.
  - `deleteProduct(id)`: impide eliminar el último producto del catálogo. Si el producto eliminado era el mostrado en el widget (`state.widgetId`), reasigna `widgetId` al primer producto restante.
  - `adjust(id, difference, source)`: rechaza `difference == 0`, delega la validación de límites a `Inventory.adjust()`, guarda el producto actualizado e inserta el `Movement` al inicio de la lista (`index 0`).
  - `record(...)`: mantiene un tope de **200 movimientos** en historial (`state.history.subList(200, ...).clear()`).

- **Control del producto en el Widget:**
  - `widgetProduct()`: devuelve el producto asociado a `widgetId` o el primero disponible si no existiera.
  - `widgetPosition()`: calcula la posición `1..N` dentro de la lista ya ordenada (`products()`), usada en el encabezado del widget (ejemplo: `Bebidas · 1/4`).
  - `selectForWidget(id)`: fija un producto específico para el widget.
  - `cycleWidgetProduct(step)`: avanza (`+1`) o retrocede (`-1`) circularmente sobre la lista ordenada usando aritmética modular.

- **Serialización JSON (`read()` / `save()`):**
  Almacena un objeto JSON único con 4 propiedades: `widgetId`, `categories` (arreglo de strings), `products` (arreglo de objetos) e `history` (arreglo de objetos). Usa `.apply()` para escritura asíncrona en disco.

---

### 4.3 Capa de Vista y Control (`edu.espe.alacena.view`)

#### `MainActivity.java`
Implementa una arquitectura **Single-Activity** (una sola `Activity` heredando de `android.app.Activity`, sin Fragments ni librerías externas de UI). Carga el layout base `R.layout.activity_main` y construye los componentes dinámicamente en Java dentro de los contenedores `content` y `footer`.

- **Manejo de ciclo de vida, intents y sistema:**
  - `onCreate`: inicializa `InventoryStore`, restaura estado ante rotaciones (`showHistory`, `detailId`, `searchQuery`, `activeFilter`) o lee el extra `OPEN_PRODUCT` si la app fue abierta desde el widget. Configura `OnApplyWindowInsetsListener` (API ≥ 30) para respetar barras del sistema y *display cutout*, y registra `OnBackInvokedCallback` (API ≥ 33) para navegación atrás predictiva.
  - `onNewIntent`: cuando la actividad ya existía (`FLAG_ACTIVITY_CLEAR_TOP`) y el usuario toca el widget, actualiza `detailId` y navega al detalle de ese producto.
  - `onStart` / `onStop`: registra y desregistra el `OnSharedPreferenceChangeListener` en `InventoryStore`.
  - `goBack()`: si está en detalle o en historial regresa al catálogo; si ya está en el catálogo cierra la `Activity`.

- **Las tres pantallas principales (gestionadas por `render(retainScroll, animateEntrance)`):**

  1. **Catálogo (`renderCatalog` + `populateCatalogList` + `buildProductCard`):**
     - **Barra superior (`renderTopBar`):** icono de Alacena, marca `"Alacena"` y botones `"Categorías"` y `"Widget"`.
     - **Pestañas (`renderUnderlineTabs`):** alterna entre `"Inventario"` y `"Movimientos"`.
     - **Tarjeta Hero:** muestra la suma total de unidades en inventario (`totalUnits`), número de productos y conteo de alertas (`"✕ N agotado(s)"`, `"▲ N stock bajo"` o `"✓ Sin alertas"`).
     - **Buscador:** `EditText` con `TextWatcher` que filtra en tiempo real por coincidencia en `product.name` o `product.category`, más botón `"✕"` para limpiar la búsqueda.
     - **Filtros horizontales:** `"Todos N"`, `"▲ Bajo N"` y `"✕ Agotados N"`.
     - **Tarjetas de producto:** muestran nombre, estado semántico (`✓ Suficiente`, `▲ Bajo`, `✕ Agotado`), categoría, mínimo, etiqueta `· ● Widget` si está vinculado al widget, cantidad en fuente tabular (`tnum`) y botones rápidos `−` y `+`. Al tocar la tarjeta se abre su vista de detalle.
     - **Pie fijo (`footer`):** botón de acento `"Agregar producto"`.

  2. **Detalle de producto (`renderProductDetail`):**
     - Cabecera con botón `"Inventario"` (regresar) y `"Editar"`.
     - Tarjeta destacada con cantidad en `46sp` (`ACCESSIBILITY_LIVE_REGION_POLITE`), estado, barra de progreso horizontal (`createProgressBar` con `stockPercent()`) y texto `"Mínimo: X u."`.
     - Fila de ajuste rápido de 4 botones: `−5`, `−1`, `+1`, `+5` (se deshabilitan automáticamente si superarían `0` o `9999`).
     - Botones `"Salida"` y `"Entrada"` que abren `movementForm(...)` para ingresar una cantidad personalizada y una nota opcional.
     - Botón de integración con widget: si ya está en el widget muestra `"Fijar widget en escritorio"` (`pinWidget()`, que usa `AppWidgetManager.requestPinAppWidget` o muestra instrucciones manuales si el launcher no lo soporta); si no lo está, muestra `"Mostrar en el widget"`.
     - Botón `"Eliminar producto"` con cuadro de confirmación `AlertDialog`.

  3. **Historial de movimientos (`renderHistory`):**
     - Lista los eventos registrados agrupados bajo encabezados por día (`SimpleDateFormat("d 'de' MMMM", new Locale("es", "EC"))`) y hora (`HH:mm`).
     - Destaca en color azul informativo (`R.color.status_info`) los movimientos cuyo origen empieza por `"Widget"`.
     - Muestra el cambio con signo (`+N` verde / `−N` rojo) y el saldo resultante (`"Saldo N"`).
     - Implementa paginación local de `PAGE_SIZE = 30` registros con botón `"Ver más"`.

- **Diálogos y UX:**
  - `showFormDialog`: centraliza la creación/edición de productos, registro de entradas/salidas y nueva categoría inline. Captura `IllegalArgumentException` del dominio/store y muestra el error directamente dentro del formulario sin cerrar el diálogo.
  - `showCategoriesDialog`: permite crear nuevas categorías y eliminar existentes con diálogo de confirmación y validación en vivo.
  - Animaciones y háptica: `animateSlideIn` (entrada suave con `DecelerateInterpolator`), `popView` (rebote con `OvershootInterpolator` en el contador recién actualizado) y vibración sutil (`KEYBOARD_TAP` / `CLOCK_TICK`).

---

### 4.4 Capa de Widget (`edu.espe.alacena.widget`)

#### `InventoryWidget.java`
Extiende `AppWidgetProvider` (subclase de `BroadcastReceiver`) para gestionar el widget en el escritorio del sistema Android:

- **Acciones de broadcast soportadas en `onReceive`:**
  - `edu.espe.alacena.ADD_UNIT` (`+1`)
  - `edu.espe.alacena.ADD_FIVE_UNITS` (`+5`, limitado a `Inventory.MAXIMUM - product.quantity`)
  - `edu.espe.alacena.REMOVE_UNIT` (`−1`, siempre que `product.quantity > 0`)
  - `edu.espe.alacena.PREV_PRODUCT` (`‹`) y `edu.espe.alacena.NEXT_PRODUCT` (`›`)
  - **Protección contra clics desfasados:** Al pulsar botones de ajuste, valida `expectedId` enviado en el `Intent` contra `store.widgetProduct().id` para evitar modificar otro producto si el estado cambió justo antes.
- **Construcción de `RemoteViews` (`createViews`):**
  - Enlaza `R.layout.widget_inventory`.
  - Actualiza nombre, metadatos (`categoría · posición/total`), cantidad y estado.
  - Alterna la visibilidad entre tres `ProgressBar` distintas (`widget_bar_ok`, `widget_bar_low`, `widget_bar_empty`) según el estado del stock, asignando el progreso calculado por `inventory.stockPercent()`.
  - Habilita o deshabilita cada botón mediante `views.setBoolean(id, "setEnabled", condición)`.
  - Configura **5 `PendingIntent.getBroadcast`** (request codes `10`–`14`) con `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT` y una URI única (`alacena://product/<id>/<action>`) para evitar colisiones de caché de `Intent` en Android.
  - Configura **1 `PendingIntent.getActivity`** (request code `20`) sobre la cabecera y el cuerpo del widget (`widget_heading` y `widget_body_open`) para abrir `MainActivity` directamente en el producto mostrado (`OPEN_PRODUCT`).

---

## 5. Configuración XML, Diseño Visual y Recursos

### `AndroidManifest.xml`
- Declara `MainActivity` como actividad principal (`MAIN` / `LAUNCHER`, `exported="true"`).
- Declara `InventoryWidget` como `<receiver>` (`exported="false"`) escuchando `android.appwidget.action.APPWIDGET_UPDATE` y enlazado a `@xml/inventory_widget_info`.

### `inventory_widget_info.xml` y `widget_inventory.xml`
- Tamaño objetivo: `4 × 2` celdas (`minWidth="250dp"`, `minHeight="146dp"`), redimensionable horizontal y verticalmente (`minResizeWidth="220dp"`, `minResizeHeight="132dp"`).
- `updatePeriodMillis="0"`: no usa actualizaciones periódicas automáticas por batería; se actualiza de forma reactiva ante acciones del usuario o cambios desde la app.

### Sistema de diseño y soporte de temas (`colors.xml`, `values-night/`, `themes.xml`, `drawable/`)
- **Paleta 70/20/10:**
  - **70% Neutros:** fondo `canvas` (`#F8FAFC` en claro / `#0F172A` en oscuro) y tarjetas `paper` (`#FFFFFF` / `#1E293B`).
  - **20% Primario:** azul petróleo (`#1F4E79`) en barras, pestañas, tarjetas hero y superficie del widget.
  - **10% Acento y semánticos:** naranja `#FF8A3D` en acción principal (`Agregar producto`), verde (`status_ok`), ámbar (`status_low`) y rojo (`status_empty`).
- **Componentes visuales:** botones con efecto `ripple` (`bg_action_accent.xml`, `bg_action_add.xml`, `bg_action_remove.xml`) y selectores de estado habilitado/presionado/deshabilitado en el widget (`bg_widget_btn_*.xml`).

---

## 6. Compilación y Ejecución

### Requisitos previos
- **JDK 17** o superior.
- **Android SDK 36**.
- Emulador o dispositivo físico con **Android 8.1 (API 27)** o superior.

### Comandos desde la raíz del proyecto (`control_inventario`)

En **macOS / Linux**:
```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n edu.espe.alacena/.view.MainActivity
```

En **Windows (PowerShell)**:
```powershell
.\gradlew.bat :app:assembleDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n edu.espe.alacena/.view.MainActivity
```

### Flujo de prueba recomendado para el informe
1. Abrir **Alacena** y observar el orden prioritario inicial (`Leche de almendra` agotada, `Vasos térmicos 12oz` bajo, `Café de altura` y `Filtros V60` suficientes).
2. Probar el buscador, los filtros (`Todos`, `Bajo`, `Agotados`) y la gestión de categorías en la barra superior.
3. Crear un producto con **Agregar producto**, entrar a su detalle y registrar una **Entrada** y una **Salida** (verificando que se rechazan salidas mayores al saldo disponible).
4. Fijar el widget desde el botón **Widget** → **Fijar widget** (o desde el menú de widgets de Android), probar `‹`, `›`, `−1`, `+1`, `+5` y verificar en la pestaña **Movimientos** que los cambios quedan registrados con origen `Widget` o `Widget (+5)`.
