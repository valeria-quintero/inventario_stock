package com.example.inventariostock.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.google.zxing.integration.android.IntentIntegrator

class ScannerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Al girar la pantalla Android recrea la actividad: no se vuelve a abrir la camara
        if (savedInstanceState == null) {
            iniciarScanner()
        }
    }

    private fun iniciarScanner() {
        val integrator = IntentIntegrator(this)
        integrator.setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
        integrator.setPrompt("Escanea un código QR")
        integrator.setBeepEnabled(true)
        integrator.setOrientationLocked(false)
        integrator.initiateScan()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)

        if (result != null) {
            val contenido = result.contents?.trim()

            if (!contenido.isNullOrEmpty()) {
                val intent = Intent(this, ResultadoQRActivity::class.java)
                intent.putExtra("codigo", contenido)
                startActivity(intent)
            } else if (data?.getBooleanExtra("MISSING_CAMERA_PERMISSION", false) == true) {
                // CU-12: precondicion; sin permiso se avisa en lugar de cerrar sin explicacion
                Toast.makeText(
                    this,
                    "Se necesita el permiso de cámara para escanear códigos QR",
                    Toast.LENGTH_LONG
                ).show()
            }
            finish()
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }
}
