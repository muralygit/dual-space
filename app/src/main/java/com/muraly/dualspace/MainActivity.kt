package com.muraly.dualspace

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var adapter: AppAdapter
    private lateinit var empty: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.inflateMenu(R.menu.main)
        toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_about) {
                showAbout()
                true
            } else {
                false
            }
        }

        empty = findViewById(R.id.empty)
        adapter = AppAdapter(
            onClick = { launch(it) },
            onLongClick = { row, anchor -> showMenu(row, anchor) }
        )
        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = GridLayoutManager(this, 3)
        list.adapter = adapter

        findViewById<ExtendedFloatingActionButton>(R.id.fab_add).setOnClickListener {
            startActivity(Intent(this, PickerActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdownNow()
    }

    private fun refresh() {
        worker.execute {
            val rows = Engine.clones(this)
            runOnUiThread {
                adapter.submit(rows)
                empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun launch(row: AppRow) {
        if (!Engine.launch(row.pkg)) {
            Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun showMenu(row: AppRow, anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, R.string.open)
        popup.menu.add(0, 2, 1, R.string.add_shortcut)
        popup.menu.add(0, 3, 2, R.string.remove)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> launch(row)
                2 -> pinShortcut(row)
                3 -> confirmRemove(row)
            }
            true
        }
        popup.show()
    }

    private fun pinShortcut(row: AppRow) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            Toast.makeText(this, R.string.shortcut_unsupported, Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(this, LaunchActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(LaunchActivity.EXTRA_PKG, row.pkg)
        val builder = ShortcutInfoCompat.Builder(this, "clone_" + row.pkg)
            .setShortLabel(getString(R.string.clone_label, row.label))
            .setIntent(intent)
        val icon = row.icon
        if (icon != null) {
            builder.setIcon(IconCompat.createWithBitmap(icon.toBitmap(128, 128)))
        }
        ShortcutManagerCompat.requestPinShortcut(this, builder.build(), null)
    }

    private fun confirmRemove(row: AppRow) {
        AlertDialog.Builder(this)
            .setTitle(R.string.remove)
            .setMessage(getString(R.string.remove_message, row.label))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.remove) { _, _ ->
                worker.execute {
                    val ok = Engine.remove(this, row.pkg)
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            if (ok) R.string.removed else R.string.remove_failed,
                            Toast.LENGTH_SHORT
                        ).show()
                        refresh()
                    }
                }
            }
            .show()
    }

    private fun showAbout() {
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.app_name)
            .setMessage(getString(R.string.about_message, version))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }
}
