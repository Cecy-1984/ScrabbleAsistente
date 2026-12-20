# Archivos de integración: verbos conjugados para ScrabbleAsistente

## Qué incluye
- `VerbDictionary.kt`: lector Kotlin actualizado para cargar y consultar formas verbales desde `assets` (ignora tildes al buscar por atril preservando la `ñ`, y soporta comodines `?` o `*`).
- `scripts/descargar_diccionario.ps1`: descarga la lista pública de formas verbales y la coloca en `app/src/main/assets/verbos_conjugados.txt`.

## Instalación
1. Descomprimí este ZIP en la carpeta raíz de tu proyecto Android (la carpeta que contiene `app/`).
2. Copiá `VerbDictionary.kt` a `app/src/main/java/com/example/scrabbleasistente/`.
3. Abrí PowerShell en la carpeta raíz del proyecto.
4. Ejecutá:
   `powershell -ExecutionPolicy Bypass -File .\scripts\descargar_diccionario.ps1`
5. Ejemplos de uso en Kotlin:
   ```kotlin
   // Verificar si una palabra existe (exacta)
   val existe = VerbDictionary.contains(context, "coméis")

   // Verificar ignorando tildes (pero respetando la ñ)
   val existeSinTilde = VerbDictionary.contains(context, "comeis", ignoreAccents = true)

   // Buscar por atril (sin tildes, soporta comodines '?' o '*')
   val jugadas = VerbDictionary.findByRack(context, "ABOREAS?")
   ```
