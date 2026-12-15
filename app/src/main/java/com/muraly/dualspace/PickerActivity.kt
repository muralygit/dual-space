package com.muraly.dualspace

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import java.util.concurrent.Executors

class PickerActivity : AppCompatActivity() {

    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var adapter: AppAdapter
    private lateinit var progress: ProgressBar
    private var all: List<AppRow> = emptyList()
    private var busy = false
    private var userId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_picker)
        userId = intent.getIntExtra(EXTRA_USER, 0)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationOnClickListener { finish() }

        progress = findViewById(R.id.progress)
        adapter = AppAdapter(onClick = { install(it) })
        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = GridLayoutManager(this, 3)
        list.adapter = adapter

        findViewById<EditText>(R.id.search).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                filter(s?.toString().orEmpty())
            }
        })

        load()
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdownNow()
    }

    private fun load() {
        progress.visibility = View.VISIBLE
        worker.execute {
            val rows = Engine.deviceApps(this, userId)
            runOnUiThread {
                all = rows
                progress.visibility = View.GONE
                adapter.submit(rows)
            }
        }
    }

    private fun filter(query: String) {
        val q = query.trim()
        adapter.submit(
            if (q.isEmpty()) all
            else all.filter { it.label.contains(q, ignoreCase = true) || it.pkg.contains(q, ignoreCase = true) }
        )
    }

    private fun install(row: AppRow) {
        if (busy) return
        busy = true
        progress.visibility = View.VISIBLE
        worker.execute {
            val ok = Engine.install(this, row.pkg, userId)
            runOnUiThread {
                busy = false
                progress.visibility = View.GONE
                if (ok) {
                    Toast.makeText(this, getString(R.string.added, row.label), Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    Toast.makeText(this, R.string.add_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    companion object {
        const val EXTRA_USER = "user"
    }
}
