package com.muraly.dualspace

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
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
    private lateinit var toolbar: MaterialToolbar
    private var userId = 0
    private var busy = false

    private val pickApk = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) installApk(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        toolbar = findViewById(R.id.toolbar)
        toolbar.inflateMenu(R.menu.main)
        toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_about -> { showAbout(); true }
                R.id.action_space -> { showSpaces(); true }
                R.id.action_rename -> { showRename(); true }
                R.id.action_delete -> { confirmDeleteSpace(); true }
                R.id.action_apk -> { pickApk.launch("application/vnd.android.package-archive"); true }
                else -> false
            }
        }
        userId = Engine.currentSpace(this)
        updateTitle()

        empty = findViewById(R.id.empty)
        adapter = AppAdapter(
            onClick = { launch(it) },
            onLongClick = { row, anchor -> showMenu(row, anchor) }
        )
        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = GridLayoutManager(this, 3)
        list.adapter = adapter

        findViewById<ExtendedFloatingActionButton>(R.id.fab_add).setOnClickListener {
            startActivity(Intent(this, PickerActivity::class.java).putExtra(PickerActivity.EXTRA_USER, userId))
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
            val rows = Engine.clones(this, userId)
            runOnUiThread {
                adapter.submit(rows)
                empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun launch(row: AppRow) {
        if (!Engine.launch(row.pkg, userId)) {
            Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun showMenu(row: AppRow, anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, R.string.open)
        popup.menu.add(0, 2, 1, R.string.add_shortcut)
        popup.menu.add(0, 4, 2, R.string.force_stop)
        popup.menu.add(0, 5, 3, R.string.clear_data)
        popup.menu.add(0, 3, 4, R.string.remove)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> launch(row)
                2 -> pinShortcut(row)
                3 -> confirmRemove(row)
                4 -> forceStop(row)
                5 -> confirmClearData(row)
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
            .putExtra(LaunchActivity.EXTRA_USER, userId)
        val builder = ShortcutInfoCompat.Builder(this, "clone_${userId}_" + row.pkg)
            .setShortLabel(getString(R.string.clone_label, row.label))
            .setIntent(intent)
        val icon = row.icon
        if (icon != null) {
            builder.setIcon(IconCompat.createWithBitmap(icon.toBitmap(128, 128)))
        }
        ShortcutManagerCompat.requestPinShortcut(this, builder.build(), null)
    }

    private fun forceStop(row: AppRow) {
        worker.execute {
            val ok = Engine.forceStop(row.pkg, userId)
            runOnUiThread {
                Toast.makeText(
                    this,
                    if (ok) R.string.stopped else R.string.action_unsupported,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun confirmClearData(row: AppRow) {
        AlertDialog.Builder(this)
            .setTitle(R.string.clear_data)
            .setMessage(getString(R.string.clear_data_message, row.label))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.clear_data) { _, _ ->
                worker.execute {
                    val ok = Engine.clearData(row.pkg, userId)
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            if (ok) R.string.data_cleared else R.string.action_unsupported,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .show()
    }

    private fun confirmRemove(row: AppRow) {
        AlertDialog.Builder(this)
            .setTitle(R.string.remove)
            .setMessage(getString(R.string.remove_message, row.label))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.remove) { _, _ ->
                worker.execute {
                    val ok = Engine.remove(this, row.pkg, userId)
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

    private fun updateTitle() {
        toolbar.title = getString(R.string.app_name)
        toolbar.subtitle = Engine.spaceName(this, userId)
    }

    private fun showSpaces() {
        val ids = Engine.spaceIds(this)
        val names = Array(ids.size + 1) {
            if (it < ids.size) Engine.spaceName(this, ids[it]) else getString(R.string.new_space)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.switch_space)
            .setSingleChoiceItems(names, ids.indexOf(userId)) { dialog, which ->
                dialog.dismiss()
                worker.execute {
                    val id = if (which < ids.size) {
                        Engine.setCurrentSpace(this, ids[which])
                        ids[which]
                    } else {
                        Engine.addSpace(this)
                    }
                    runOnUiThread {
                        userId = id
                        updateTitle()
                        refresh()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showRename() {
        val input = EditText(this).apply {
            setText(Engine.spaceName(this@MainActivity, userId))
            setSelectAllOnFocus(true)
            setSingleLine()
            hint = getString(R.string.rename_hint)
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.rename_space)
            .setView(box)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                Engine.renameSpace(this, userId, input.text.toString())
                updateTitle()
            }
            .show()
    }

    private fun confirmDeleteSpace() {
        if (Engine.spaceIds(this).size <= 1) {
            Toast.makeText(this, R.string.delete_last_space, Toast.LENGTH_LONG).show()
            return
        }
        val name = Engine.spaceName(this, userId)
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_space)
            .setMessage(getString(R.string.delete_space_message, name))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.delete_space) { _, _ ->
                val doomed = userId
                worker.execute {
                    Engine.deleteSpace(this, doomed)
                    val next = Engine.currentSpace(this)
                    runOnUiThread {
                        userId = next
                        updateTitle()
                        refresh()
                        Toast.makeText(this, R.string.space_deleted_toast, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun installApk(uri: Uri) {
        if (busy) return
        busy = true
        Toast.makeText(this, R.string.installing, Toast.LENGTH_SHORT).show()
        worker.execute {
            val err = Engine.installApk(this, uri, userId)
            runOnUiThread {
                busy = false
                if (err == null) {
                    Toast.makeText(this, R.string.apk_installed, Toast.LENGTH_SHORT).show()
                    refresh()
                } else {
                    AlertDialog.Builder(this)
                        .setTitle(R.string.apk_failed)
                        .setMessage(err)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }
            }
        }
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
