package com.duckduckgo.browser.ui.browsermenu

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.browser.ui.R
import com.duckduckgo.browser.ui.databinding.RowDilobraActionBinding
import com.duckduckgo.common.ui.view.text.DaxTextView

/** A draft is kept until Done, so Back and Cancel never affect the current layout. */
class ActionEditor(
    private val choices: Map<String, String>,
    selected: List<String>,
    private val defaults: List<String>,
) {
    private val enabled = selected.toMutableSet()
    private val order = (selected + choices.keys).distinct().filter { it in choices }.toMutableList()

    fun content(context: Context): LinearLayout {
        val list = RecyclerView(context)
        list.layoutManager = LinearLayoutManager(context)
        val adapter = Rows()
        list.adapter = adapter
        adapter.touch.attachToRecyclerView(list)
        val padding = (20 * context.resources.displayMetrics.density).toInt()
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(DaxTextView(context).apply {
                setText(R.string.dilobraActionHint)
                textSize = 14f
                setPadding(padding, padding / 2, padding, padding / 2)
            })
            addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        return panel
    }

    fun selection() = order.filter { it in enabled }

    fun reset(panel: LinearLayout) {
        val adapter = (panel.getChildAt(1) as RecyclerView).adapter ?: return
        enabled.clear()
        enabled.addAll(defaults)
        order.clear()
        order.addAll((defaults + choices.keys).distinct().filter { it in choices })
        adapter.notifyItemRangeChanged(0, order.size)
    }

    fun show(context: Context, title: String, save: (List<String>) -> Unit): AlertDialog {
        val panel = content(context)
        val dialog = AlertDialog.Builder(context)
            .setTitle(title)
            .setView(panel)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.dilobraActionReset, null)
            .setPositiveButton(R.string.dilobraActionSave) { _, _ -> save(selection()) }
            .show()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            reset(panel)
        }
        return dialog
    }

    private class Row(val binding: RowDilobraActionBinding) : RecyclerView.ViewHolder(binding.root)

    private inner class Rows : RecyclerView.Adapter<Row>() {
        val touch = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            ItemTouchHelper.START or ItemTouchHelper.END,
        ) {
            override fun onMove(rv: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder) =
                move(from.bindingAdapterPosition, to.bindingAdapterPosition)

            override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) {
                val pos = holder.bindingAdapterPosition
                val key = order.getOrNull(pos) ?: return
                if (!enabled.add(key)) enabled.remove(key)
                notifyItemChanged(pos)
            }
        })

        private fun move(from: Int, to: Int): Boolean {
            if (from !in order.indices || to !in order.indices) return false
            order.add(to, order.removeAt(from))
            notifyItemMoved(from, to)
            return true
        }

        override fun getItemCount() = order.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Row(RowDilobraActionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        @SuppressLint("ClickableViewAccessibility")
        override fun onBindViewHolder(holder: Row, position: Int) {
            val key = order[position]
            val label = choices.getValue(key)
            with(holder.binding) {
                actionLabel.text = label
                actionSwitch.contentDescription = label
                actionSwitch.setOnCheckedChangeListener(null)
                actionSwitch.isChecked = key in enabled
                actionSwitch.setOnCheckedChangeListener { _, on ->
                    if (on) enabled.add(key) else enabled.remove(key)
                }
                root.setOnClickListener { actionSwitch.toggle() }
                dragHandle.setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) touch.startDrag(holder)
                    false
                }
                ViewCompat.replaceAccessibilityAction(root, AccessibilityActionCompat.ACTION_SCROLL_UP,
                    root.context.getString(R.string.dilobraMoveUp, label)) { _, _ ->
                    move(holder.bindingAdapterPosition, holder.bindingAdapterPosition - 1)
                }
                ViewCompat.replaceAccessibilityAction(root, AccessibilityActionCompat.ACTION_SCROLL_DOWN,
                    root.context.getString(R.string.dilobraMoveDown, label)) { _, _ ->
                    move(holder.bindingAdapterPosition, holder.bindingAdapterPosition + 1)
                }
            }
        }
    }
}
