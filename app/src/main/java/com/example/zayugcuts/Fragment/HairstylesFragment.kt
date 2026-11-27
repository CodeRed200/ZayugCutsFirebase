
package com.example.zayugcuts.Fragment

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.zayugcuts.MainActivity
import com.example.zayugcuts.R
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import java.util.Locale

class HairstylesFragment : Fragment(R.layout.fragment_hairstyles) {

    companion object {
        private const val COLLECTION = "hairstyles"

        private const val BROWN = "#68452F"
        private const val DARK_BROWN = "#2C211A"
        private const val MUTED = "#82756A"
        private const val GREEN = "#2F7757"
        private const val RED = "#A84338"
    }

    private lateinit var db: FirebaseFirestore

    private lateinit var hairstyleCount: TextView
    private lateinit var listSubtitle: TextView
    private lateinit var searchInput: EditText

    private lateinit var addButton: Button
    private lateinit var emptyAddButton: Button

    private lateinit var recyclerView: RecyclerView
    private lateinit var emptyLayout: View
    private lateinit var emptyMessage: TextView
    private lateinit var progressBar: ProgressBar

    private lateinit var adapter: HairstyleAdapter

    private val hairstyles = mutableListOf<Hairstyle>()

    private var hairstyleListener: ListenerRegistration? = null
    private var searchWatcher: TextWatcher? = null

    private data class Hairstyle(
        val documentId: String,
        val rowNumber: Long,
        val name: String,
        val active: Boolean
    )

    // ---------------------------------------------------------
    // INITIALIZE
    // ---------------------------------------------------------

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val mainActivity = activity as? MainActivity

        if (mainActivity == null) {
            showToast(getString(R.string.hairstyles_connection_error))
            return
        }

        db = mainActivity.getFirestoreInstance()

        initializeViews(view)
        setupRecyclerView()
        setupButtons()
        setupSearch()
        loadHairstyles()
    }

    private fun initializeViews(view: View) {
        hairstyleCount = view.findViewById(R.id.tvHairstyleCount)
        listSubtitle = view.findViewById(R.id.tvHairstyleListSubtitle)
        searchInput = view.findViewById(R.id.etHairstyleSearch)

        addButton = view.findViewById(R.id.btnAddHairstyle)
        emptyAddButton = view.findViewById(R.id.btnEmptyAddHairstyle)

        recyclerView = view.findViewById(R.id.rvHairstyles)
        emptyLayout = view.findViewById(R.id.layoutHairstylesEmpty)
        emptyMessage = view.findViewById(R.id.tvHairstylesEmptyMessage)

        progressBar = view.findViewById(R.id.progressHairstyles)
    }

    // ---------------------------------------------------------
    // BUTTONS
    // ---------------------------------------------------------

    private fun setupButtons() {
        addButton.setOnClickListener {
            showHairstyleDialog(null)
        }

        emptyAddButton.setOnClickListener {
            showHairstyleDialog(null)
        }
    }

    // ---------------------------------------------------------
    // SEARCH
    // ---------------------------------------------------------

    private fun setupSearch() {
        searchWatcher = object : TextWatcher {

            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) = Unit

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {
                updateHairstyleList()
            }

            override fun afterTextChanged(s: Editable?) = Unit
        }

        searchInput.addTextChangedListener(searchWatcher)
    }

    // ---------------------------------------------------------
    // FIRESTORE: LOAD
    // ---------------------------------------------------------

    private fun loadHairstyles() {
        progressBar.visibility = View.VISIBLE
        emptyLayout.visibility = View.GONE

        hairstyleListener?.remove()

        hairstyleListener = db.collection(COLLECTION)
            .addSnapshotListener { snapshot: QuerySnapshot?,
                                   error: FirebaseFirestoreException? ->

                if (!isAdded || view == null) {
                    return@addSnapshotListener
                }

                progressBar.visibility = View.GONE

                if (error != null) {
                    showToast(
                        getString(
                            R.string.hairstyles_load_error,
                            error.localizedMessage ?: ""
                        )
                    )

                    updateHairstyleList()
                    return@addSnapshotListener
                }

                if (snapshot == null) return@addSnapshotListener

                hairstyles.clear()

                snapshot.documents.forEachIndexed { index, document ->

                    val name = document.getString("name").orEmpty()

                    if (name.isBlank()) {
                        return@forEachIndexed
                    }

                    val rowNumber = document.getLong("rowNumber")
                        ?: document.id.removePrefix("r").toLongOrNull()
                        ?: (index + 2).toLong()

                    hairstyles.add(
                        Hairstyle(
                            documentId = document.id,
                            rowNumber = rowNumber,
                            name = name,
                            active = document.getBoolean("active") ?: true
                        )
                    )
                }

                hairstyles.sortBy {
                    it.rowNumber
                }

                updateHairstyleList()
            }
    }

    // ---------------------------------------------------------
    // FIRESTORE: ADD
    // ---------------------------------------------------------

    private fun addHairstyle(
        name: String,
        active: Boolean,
        dialog: AlertDialog
    ) {
        setLoading(true)

        db.collection(COLLECTION)
            .get()
            .addOnSuccessListener { snapshot ->

                if (!isAdded) return@addOnSuccessListener

                val highestRow = snapshot.documents
                    .mapIndexed { index, document ->
                        document.getLong("rowNumber")
                            ?: document.id.removePrefix("r").toLongOrNull()
                            ?: (index + 2).toLong()
                    }
                    .maxOrNull() ?: 1L

                val nextRow = maxOf(
                    highestRow + 1L,
                    snapshot.size().toLong() + 1L,
                    2L
                )

                val documentId =
                    "r${nextRow.toString().padStart(8, '0')}"

                val data = mapOf(
                    "name" to name,
                    "active" to active,
                    "rowNumber" to nextRow,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )

                db.collection(COLLECTION)
                    .document(documentId)
                    .set(data)
                    .addOnSuccessListener {

                        if (!isAdded) return@addOnSuccessListener

                        setLoading(false)
                        dialog.dismiss()

                        showToast(
                            getString(R.string.hairstyles_added)
                        )
                    }
                    .addOnFailureListener { error ->

                        if (!isAdded) return@addOnFailureListener

                        setLoading(false)

                        showToast(
                            getString(
                                R.string.hairstyles_add_error,
                                error.localizedMessage ?: ""
                            )
                        )
                    }
            }
            .addOnFailureListener { error ->

                if (!isAdded) return@addOnFailureListener

                setLoading(false)

                showToast(
                    getString(
                        R.string.hairstyles_prepare_error,
                        error.localizedMessage ?: ""
                    )
                )
            }
    }

    // ---------------------------------------------------------
    // FIRESTORE: EDIT
    // ---------------------------------------------------------

    private fun updateHairstyle(
        item: Hairstyle,
        name: String,
        active: Boolean,
        dialog: AlertDialog
    ) {
        setLoading(true)

        val data = mapOf(
            "name" to name,
            "active" to active,
            "rowNumber" to item.rowNumber,
            "updatedAt" to FieldValue.serverTimestamp()
        )

        db.collection(COLLECTION)
            .document(item.documentId)
            .set(data, SetOptions.merge())
            .addOnSuccessListener {

                if (!isAdded) return@addOnSuccessListener

                setLoading(false)
                dialog.dismiss()

                showToast(
                    getString(R.string.hairstyles_updated)
                )
            }
            .addOnFailureListener { error ->

                if (!isAdded) return@addOnFailureListener

                setLoading(false)

                showToast(
                    getString(
                        R.string.hairstyles_update_error,
                        error.localizedMessage ?: ""
                    )
                )
            }
    }

    // ---------------------------------------------------------
    // ADD / EDIT DIALOG
    // ---------------------------------------------------------

    private fun showHairstyleDialog(existing: Hairstyle?) {
        val context = requireContext()

        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }

        val nameInput = EditText(context).apply {
            hint = getString(R.string.hairstyles_name_hint)
            setText(existing?.name.orEmpty())

            textSize = 14f
            setTextColor(DARK_BROWN.toColorInt())
            setHintTextColor("#A18F80".toColorInt())

            setSingleLine(true)

            inputType =
                android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS

            setPadding(dp(13), dp(11), dp(13), dp(11))
            background = inputBackground()
        }

        val activeCheckbox = CheckBox(context).apply {
            text = getString(R.string.hairstyles_active_checkbox)
            textSize = 12f
            setTextColor(BROWN.toColorInt())

            buttonTintList = ColorStateList.valueOf(
                BROWN.toColorInt()
            )

            isChecked = existing?.active ?: true
        }

        form.addView(
            TextView(context).apply {
                text = getString(R.string.hairstyles_field_label)
                textSize = 10f
                setTextColor(BROWN.toColorInt())
                typeface = Typeface.DEFAULT_BOLD
                letterSpacing = 0.05f
                setPadding(0, 0, 0, dp(8))
            }
        )

        form.addView(
            nameInput,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(50)
            ).apply {
                bottomMargin = dp(10)
            }
        )

        form.addView(
            activeCheckbox,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(5)
            }
        )

        val dialog = AlertDialog.Builder(context)
            .setTitle(
                getString(
                    if (existing == null) {
                        R.string.hairstyles_dialog_add_title
                    } else {
                        R.string.hairstyles_dialog_edit_title
                    }
                )
            )
            .setView(form)
            .setNegativeButton(
                R.string.hairstyles_cancel,
                null
            )
            .setPositiveButton(
                if (existing == null) {
                    R.string.hairstyles_add_button
                } else {
                    R.string.hairstyles_save_button
                },
                null
            )
            .create()

        dialog.setOnShowListener {

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener {

                    val name = nameInput.text.toString()
                        .trim()
                        .replace(Regex("\\s+"), " ")

                    val active = activeCheckbox.isChecked

                    if (name.isBlank()) {
                        nameInput.error =
                            getString(R.string.hairstyles_name_required)

                        nameInput.requestFocus()
                        return@setOnClickListener
                    }

                    if (name.length > 100) {
                        nameInput.error =
                            getString(R.string.hairstyles_name_too_long)

                        return@setOnClickListener
                    }

                    val duplicate = hairstyles.any {
                        it.name.equals(name, ignoreCase = true) &&
                                it.documentId != existing?.documentId
                    }

                    if (duplicate) {
                        nameInput.error =
                            getString(R.string.hairstyles_duplicate)

                        nameInput.requestFocus()
                        return@setOnClickListener
                    }

                    nameInput.error = null

                    if (existing == null) {
                        addHairstyle(
                            name = name,
                            active = active,
                            dialog = dialog
                        )
                    } else {
                        updateHairstyle(
                            item = existing,
                            name = name,
                            active = active,
                            dialog = dialog
                        )
                    }
                }
        }

        dialog.show()
    }

    // ---------------------------------------------------------
    // FIRESTORE: ACTIVATE / HIDE
    // ---------------------------------------------------------

    private fun toggleHairstyle(item: Hairstyle) {
        val newActive = !item.active

        setLoading(true)

        db.collection(COLLECTION)
            .document(item.documentId)
            .update(
                mapOf(
                    "active" to newActive,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            .addOnSuccessListener {

                if (!isAdded) return@addOnSuccessListener

                setLoading(false)

                showToast(
                    getString(
                        if (newActive) {
                            R.string.hairstyles_available_toast
                        } else {
                            R.string.hairstyles_hidden_toast
                        },
                        item.name
                    )
                )
            }
            .addOnFailureListener { error ->

                if (!isAdded) return@addOnFailureListener

                setLoading(false)

                showToast(
                    getString(
                        R.string.hairstyles_status_error,
                        error.localizedMessage ?: ""
                    )
                )
            }
    }

    // ---------------------------------------------------------
    // FIRESTORE: DELETE
    // ---------------------------------------------------------

    private fun confirmDelete(item: Hairstyle) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.hairstyles_delete_title)
            .setMessage(
                getString(
                    R.string.hairstyles_delete_message,
                    item.name
                )
            )
            .setNegativeButton(
                R.string.hairstyles_keep,
                null
            )
            .setPositiveButton(
                R.string.hairstyles_remove
            ) { _, _ ->
                deleteHairstyle(item)
            }
            .show()
    }

    private fun deleteHairstyle(item: Hairstyle) {
        setLoading(true)

        db.collection(COLLECTION)
            .document(item.documentId)
            .delete()
            .addOnSuccessListener {

                if (!isAdded) return@addOnSuccessListener

                setLoading(false)

                showToast(
                    getString(R.string.hairstyles_removed)
                )
            }
            .addOnFailureListener { error ->

                if (!isAdded) return@addOnFailureListener

                setLoading(false)

                showToast(
                    getString(
                        R.string.hairstyles_delete_error,
                        error.localizedMessage ?: ""
                    )
                )
            }
    }

    // ---------------------------------------------------------
    // UPDATE LIST AND SEARCH
    // ---------------------------------------------------------

    private fun updateHairstyleList() {
        if (!::adapter.isInitialized) return

        val query = searchInput.text.toString()
            .trim()
            .lowercase(Locale.getDefault())

        val filtered = hairstyles.filter { item ->
            query.isBlank() ||
                    item.name.lowercase(Locale.getDefault()).contains(query)
        }

        adapter.submitList(filtered)

        val activeCount = hairstyles.count { it.active }
        val hiddenCount = hairstyles.count { !it.active }

        hairstyleCount.text = hairstyles.size.toString()

        listSubtitle.text = getString(
            R.string.hairstyles_summary,
            activeCount,
            hiddenCount
        )

        if (filtered.isEmpty()) {
            recyclerView.visibility = View.GONE
            emptyLayout.visibility = View.VISIBLE

            emptyMessage.text = if (query.isNotBlank()) {
                getString(
                    R.string.hairstyles_empty_search,
                    query
                )
            } else {
                getString(R.string.hairstyles_empty_message)
            }
        } else {
            recyclerView.visibility = View.VISIBLE
            emptyLayout.visibility = View.GONE
        }
    }

    // ---------------------------------------------------------
    // RECYCLERVIEW
    // ---------------------------------------------------------

    private fun setupRecyclerView() {
        adapter = HairstyleAdapter(
            onEdit = { item ->
                showHairstyleDialog(item)
            },
            onToggle = { item ->
                toggleHairstyle(item)
            },
            onDelete = { item ->
                confirmDelete(item)
            }
        )

        recyclerView.layoutManager =
            LinearLayoutManager(requireContext())

        recyclerView.adapter = adapter
        recyclerView.setHasFixedSize(false)
    }

    private class HairstyleDiffCallback :
        DiffUtil.ItemCallback<Hairstyle>() {

        override fun areItemsTheSame(
            oldItem: Hairstyle,
            newItem: Hairstyle
        ): Boolean {
            return oldItem.documentId == newItem.documentId
        }

        override fun areContentsTheSame(
            oldItem: Hairstyle,
            newItem: Hairstyle
        ): Boolean {
            return oldItem == newItem
        }
    }

    private inner class HairstyleAdapter(
        private val onEdit: (Hairstyle) -> Unit,
        private val onToggle: (Hairstyle) -> Unit,
        private val onDelete: (Hairstyle) -> Unit
    ) : ListAdapter<Hairstyle, HairstyleAdapter.HairstyleViewHolder>(
        HairstyleDiffCallback()
    ) {

        inner class HairstyleViewHolder(
            itemView: View
        ) : RecyclerView.ViewHolder(itemView) {

            val name: TextView =
                itemView.findViewById(R.id.tvHairstyleName)

            val subtitle: TextView =
                itemView.findViewById(R.id.tvHairstyleSubtitle)

            val statusDot: View =
                itemView.findViewById(R.id.viewHairstyleStatusDot)

            val status: TextView =
                itemView.findViewById(R.id.tvHairstyleStatus)

            val editButton: Button =
                itemView.findViewById(R.id.btnEditHairstyle)

            val deleteButton: Button =
                itemView.findViewById(R.id.btnDeleteHairstyle)
        }

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): HairstyleViewHolder {

            val view = LayoutInflater.from(parent.context)
                .inflate(
                    R.layout.item_hairstyle,
                    parent,
                    false
                )

            return HairstyleViewHolder(view)
        }

        override fun onBindViewHolder(
            holder: HairstyleViewHolder,
            position: Int
        ) {
            val item = getItem(position)
            val context = holder.itemView.context

            holder.name.text = item.name

            holder.subtitle.setText(
                if (item.active) {
                    R.string.hairstyles_available
                } else {
                    R.string.hairstyles_hidden_description
                }
            )

            holder.status.setText(
                if (item.active) {
                    R.string.hairstyles_active_tap
                } else {
                    R.string.hairstyles_hidden_tap
                }
            )

            val statusColor = if (item.active) {
                GREEN.toColorInt()
            } else {
                RED.toColorInt()
            }

            holder.status.setTextColor(statusColor)

            holder.status.backgroundTintList =
                ColorStateList.valueOf(
                    if (item.active) {
                        "#E7F2EA".toColorInt()
                    } else {
                        "#F8E5E2".toColorInt()
                    }
                )

            holder.statusDot.backgroundTintList =
                ColorStateList.valueOf(statusColor)

            holder.status.contentDescription = context.getString(
                if (item.active) {
                    R.string.hairstyles_active_description
                } else {
                    R.string.hairstyles_hidden_content_description
                }
            )

            holder.status.setOnClickListener {
                onToggle(item)
            }

            holder.editButton.setOnClickListener {
                onEdit(item)
            }

            holder.deleteButton.setOnClickListener {
                onDelete(item)
            }
        }
    }

    // ---------------------------------------------------------
    // UI HELPERS
    // ---------------------------------------------------------

    private fun inputBackground(): GradientDrawable {
        return GradientDrawable().apply {
            setColor("#F8F4EF".toColorInt())
            cornerRadius = dp(10).toFloat()
            setStroke(
                dp(1),
                "#E7DDD2".toColorInt()
            )
        }
    }

    private fun setLoading(loading: Boolean) {
        if (!isAdded || !::progressBar.isInitialized) return

        progressBar.visibility =
            if (loading) View.VISIBLE else View.GONE

        addButton.isEnabled = !loading
        emptyAddButton.isEnabled = !loading
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun showToast(message: String) {
        if (!isAdded) return

        Toast.makeText(
            requireContext(),
            message,
            Toast.LENGTH_SHORT
        ).show()
    }

    // ---------------------------------------------------------
    // CLEANUP
    // ---------------------------------------------------------

    override fun onDestroyView() {
        hairstyleListener?.remove()
        hairstyleListener = null

        searchWatcher?.let {
            if (::searchInput.isInitialized) {
                searchInput.removeTextChangedListener(it)
            }
        }

        searchWatcher = null

        if (::recyclerView.isInitialized) {
            recyclerView.adapter = null
        }

        super.onDestroyView()
    }
}
