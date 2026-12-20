# Navegación flotante — QA

En teléfono y pantalla exterior del foldable, la barra usa una cápsula de 58 dp, cuatro
destinos sin texto permanente, selección de color primario y botones de 48 dp de alto.
El contenido puede pasar por detrás para que el efecto de vidrio sea visible; el fin de
cada pantalla tiene espacio adicional para que el último elemento se pueda desplazar
por encima de la cápsula. La barra respeta la navegación por gestos o botones de Android.
La búsqueda oculta la cápsula y las pantallas desplegadas conservan el diseño de dos paneles.

Desenfoque de fondo real mediante [Haze 1.1.1](https://chrisbanes.github.io/haze/1.1.1/usage/)
compatible con Kotlin 2.0.21 / Compose 1.7, radio 18 dp, tinte del tema y textura sutil.
En plataformas sin blur fiable se utiliza su tinte de respaldo de alto contraste.
No se capturan bitmaps para el efecto ni se envían datos fuera del dispositivo.

## Aceptación manual — Motorola

- Plegado: deslizar una lista detrás de la cápsula; el contenido se ve borroso y los iconos nítidos.
- Probar tema claro y oscuro; contrastes suficientes incluso con gráficos detrás.
- Tocar los cuatro destinos y verificar el indicador de selección y TalkBack.
- Abrir un activo; la última noticia/acción se puede desplazar por encima de la barra.
- Abrir búsqueda con teclado y regresar: la cápsula se oculta y recupera.
- Probar gestos y navegación de tres botones; la cápsula no pisa el área del sistema.
- Abrir/cerrar el dispositivo y usar el modo mesa; sin pérdida de pantalla ni bloqueo.
- Comparar fluidez de desplazamiento al refrescar cotizaciones: sin saltos apreciables.
- Verificar hojas de alerta/cartera y mensajes de confirmación; no quedan ocultos bajo la barra.

Las capturas de Robolectric no sustituyen la validación del efecto GPU en el dispositivo físico.
