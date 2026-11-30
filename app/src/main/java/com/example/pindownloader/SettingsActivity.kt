package com.example.pindownloader

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        Store.init(this)

        val etFolder = findViewById<EditText>(R.id.etFolder)
        val etConc = findViewById<EditText>(R.id.etConc)
        val btnSave = findViewById<Button>(R.id.btnSave)

        etFolder.setText(Store.getFolder())
        etConc.setText(Store.getConcurrency().toString())

        btnSave.setOnClickListener {
            val folder = etFolder.text.toString().trim().ifEmpty { "PinDownloader" }
            val conc = etConc.text.toString().toIntOrNull()?.coerceIn(1, 10) ?: 3
            Store.setFolder(folder)
            Store.setConcurrency(conc)
            Toast.makeText(this, "تم الحفظ", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
