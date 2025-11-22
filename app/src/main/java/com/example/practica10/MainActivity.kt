package com.example.practica10

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.AdapterView
import android.widget.SeekBar
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.practica10.databinding.ActivityMainBinding
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val WRITE_STORAGE_PERMISSION_CODE = 101
    private val GALLERY_SUBFOLDER = "MiniPaintPro"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val paint = binding.paintView

        binding.spTool.onItemSelectedListener = object : AdapterView.
        OnItemSelectedListener{
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                // Conectando el Spinner a la propiedad currentTool
                paint.currentTool = PaintView.Tool.values()[position]
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // paleta de color - FORMATO HEXADECIMAL CORREGIDO (0xAARRGGBB)
        binding.btnCBlack.setOnClickListener { applyColor(Color.BLACK) }
        binding.btnCRed.setOnClickListener { applyColor(0xFFF44336.toInt()) }
        binding.btnCGreen.setOnClickListener { applyColor(0xFF4CAF50.toInt()) }
        binding.btnCBlue.setOnClickListener { applyColor(0xFF2196F3.toInt()) }
        binding.btnCYellow.setOnClickListener { applyColor(0xFFFFEB3B.toInt()) }

        // mezclador RGB
        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?,
                                           progress: Int,
                                           fromUser: Boolean) {
                val c = Color.rgb(binding.seekR.progress,
                    binding.seekG.progress,
                    binding.seekB.progress)
                applyColor(c)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }
        binding.seekR.setOnSeekBarChangeListener(listener)
        binding.seekG.setOnSeekBarChangeListener(listener)
        binding.seekB.setOnSeekBarChangeListener(listener)

        // grosor - CONEXIÓN CORREGIDA
        binding.seekStroke.setOnSeekBarChangeListener(object :
            SeekBar.OnSeekBarChangeListener{
            override fun onProgressChanged(seekBar: SeekBar?,
                                           progress: Int,
                                           fromUser: Boolean) {
                // CRÍTICO: Conecta el Seekbar a la propiedad pública strokeWidthPx
                paint.strokeWidthPx = progress.coerceAtLeast(1).toFloat()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // acciones
        binding.btnUndo.setOnClickListener { paint.undo() }
        binding.btnClear.setOnClickListener { paint.clearAll()}

        // NUEVA ACCIÓN: Guardar la imagen
        binding.btnSave.setOnClickListener { saveDrawing() }
    }

    private fun applyColor(color: Int){
        // CRÍTICO: Conecta la función de color a la propiedad pública currentColor
        binding.paintView.currentColor = color
        binding.vColorPreview.setBackgroundColor(color)
    }


    // LÓGICA DE GUARDADO DE IMAGEN
    private fun showSnackbar(message: String) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
    }

    private fun saveDrawing() {
        val bitmap = binding.paintView.getDrawingBitmap()
        if (bitmap == null) {
            showSnackbar("Error: El lienzo aún no está listo o está vacío.")
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val success: Boolean

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                success = saveBitmapToMediaStore(bitmap)
            } else {
                if (checkStoragePermission()) {
                    success = saveBitmapToFile(bitmap)
                } else {
                    withContext(Dispatchers.Main) {
                        requestPermissions(
                            arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                            WRITE_STORAGE_PERMISSION_CODE
                        )
                    }
                    success = false
                }
            }

            withContext(Dispatchers.Main) {
                if (success) {
                    showSnackbar("¡Dibujo guardado en la galería!")
                } else if (!success && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !checkStoragePermission()) {
                    // No mostrar el error si el fallo es porque se lanzó el diálogo de permisos
                } else {
                    showSnackbar("Error al guardar el dibujo.")
                }
            }
        }
    }

    private fun checkStoragePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveBitmapToMediaStore(bitmap: Bitmap): Boolean {
        val contentResolver = applicationContext.contentResolver
        val fileName = "MiniPaint_${System.currentTimeMillis()}.png"

        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + File.separator + GALLERY_SUBFOLDER)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        var uri: Uri? = null
        var outputStream: OutputStream? = null

        try {
            uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
            if (uri == null) return false

            outputStream = contentResolver.openOutputStream(uri)
            if (outputStream == null) return false

            bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)

            contentValues.clear()
            contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
            contentResolver.update(uri, contentValues, null, null)

            return true
        } catch (e: IOException) {
            e.printStackTrace()
            if (uri != null) { contentResolver.delete(uri, null, null) }
            return false
        } finally {
            outputStream?.close()
        }
    }

    private fun saveBitmapToFile(bitmap: Bitmap): Boolean {
        @Suppress("DEPRECATION")
        val directory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            GALLERY_SUBFOLDER
        )

        if (!directory.exists() && !directory.mkdirs()) {
            return false
        }

        val fileName = "MiniPaint_${System.currentTimeMillis()}.png"
        val file = File(directory, fileName)
        var outputStream: FileOutputStream? = null

        try {
            outputStream = FileOutputStream(file)
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
            outputStream.flush()

            android.media.MediaScannerConnection.scanFile(this, arrayOf(file.toString()), arrayOf("image/png"), null)

            return true
        } catch (e: IOException) {
            e.printStackTrace()
            return false
        } finally {
            outputStream?.close()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == WRITE_STORAGE_PERMISSION_CODE) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                saveDrawing()
            } else {
                showSnackbar("Permiso de almacenamiento denegado. No se pudo guardar el dibujo.")
            }
        }
    }
}
