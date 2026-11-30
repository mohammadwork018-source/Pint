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
        val btnSave = findViewById<Button>(R.id.btnSave)

        etFolder.setText(Store.getFolder())

        btnSave.setOnClickListener {
            val folder = etFolder.text.toString().trim().ifEmpty { "PinDownloader" }
            Store.setFolder(folder)
            Toast.makeText(this, "تم الحفظ", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
