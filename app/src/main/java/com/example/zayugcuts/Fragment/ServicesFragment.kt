
@file:Suppress("PackageName")

package com.example.zayugcuts.Fragment

import android.content.res.ColorStateList
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.toColorInt
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.zayugcuts.R
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import java.util.Locale

class ServicesFragment : Fragment(R.layout.fragment_services) {

    companion object {
        private const val COLLECTION_SERVICES = "services"

        private const val BROWN = "#68452F"
        private const val DARK = "#2C211A"
        private const val MUTED = "#82756A"
        private const val GREEN = "#2F7757"
    }

    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance()
    }

    private val servicesCollection
        get() = db.collection(COLLECTION_SERVICES)

    private lateinit var tvServiceCount: TextView
    private lateinit var tvServiceListSubtitle: TextView
    private lateinit var tvServicesEmptyMessage: TextView

    private lateinit var btnAddService: Button
    private lateinit var btnEmptyAddService: Button

    private lateinit var rvServices: RecyclerView
    private lateinit var layoutServicesEmpty: View
    private lateinit var progressServices: ProgressBar

    private lateinit var servicesAdapter: ServicesAdapter

    private var servicesListener: ListenerRegistration? = null

    private var currentServices: List<ServiceItem> = emptyList()

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        initializeViews(view)
        setupRecyclerView()
        setupButtons()

        progressServices.visibility = View.VISIBLE
        rvServices.visibility = View.GONE
        layoutServicesEmpty.visibility = View.GONE
    }

    override fun onStart() {
        super.onStart()
        listenForServices()
    }

    override fun onStop() {
        removeServicesListener()
        super.onStop()
    }

    override fun onDestroyView() {
        removeServicesListener()

        if (::rvServices.isInitialized) {
            rvServices.adapter = null
        }

        super.onDestroyView()
    }

    // ---------------------------------------------------------
    // INITIALIZATION
    // ---------------------------------------------------------

    private fun initializeViews(view: View) {
        tvServiceCount = view.findViewById(R.id.tvServiceCount)

        tvServiceListSubtitle =
            view.findViewById(R.id.tvServiceListSubtitle)

        tvServicesEmptyMessage =
            view.findViewById(R.id.tvServicesEmptyMessage)

        btnAddService = view.findViewById(R.id.btnAddService)

        btnEmptyAddService =
            view.findViewById(R.id.btnEmptyAddService)

        rvServices = view.findViewById(R.id.rvServices)

        layoutServicesEmpty =
            view.findViewById(R.id.layoutServicesEmpty)

        progressServices =
            view.findViewById(R.id.progressServices)
    }

    private fun setupRecyclerView() {
        servicesAdapter = ServicesAdapter(
            onEdit = { service ->
                showServiceDialog(service)
            },
            onDelete = { service ->
                confirmDeleteService(service)
            }
        )

        rvServices.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = servicesAdapter
            setHasFixedSize(false)
            isNestedScrollingEnabled = true
        }
    }

    private fun setupButtons() {
        btnAddService.setOnClickListener {
            showServiceDialog()
        }

        btnEmptyAddService.setOnClickListener {
            showServiceDialog()
        }
    }

    // ---------------------------------------------------------
    // FIRESTORE REAL-TIME LISTENER
    // ---------------------------------------------------------

    private fun listenForServices() {
        if (servicesListener != null) return

        progressServices.visibility = View.VISIBLE

        servicesListener = servicesCollection
            .addSnapshotListener { snapshot, error ->

                if (!isAdded || view == null) {
                    return@addSnapshotListener
                }

                progressServices.visibility = View.GONE

                if (error != null) {
                    showToast(
                        getString(
                            R.string.services_load_error,
                            error.localizedMessage
                                ?: getString(R.string.services_unknown_error)
                        )
                    )

                    if (currentServices.isEmpty()) {
                        rvServices.visibility = View.GONE
                        layoutServicesEmpty.visibility = View.VISIBLE

                        tvServicesEmptyMessage.setText(
                            R.string.services_load_empty_error
                        )
                    }

                    return@addSnapshotListener
                }

                val updatedServices = snapshot?.documents
                    ?.mapNotNull { document ->

                        val name = document
                            .getString("name")
                            ?.trim()
                            .orEmpty()

                        if (name.isBlank()) {
                            return@mapNotNull null
                        }

                        val price = (
                                document.get("pricePHP") as? Number
                                )?.toDouble() ?: 0.0

                        val description = document
                            .getString("description")
                            .orEmpty()

                        val active = document
                            .getBoolean("active") ?: true

                        val rowNumber = (
                                document.get("rowNumber") as? Number
                                )?.toLong() ?: 0L

                        ServiceItem(
                            documentId = document.id,
                            name = name,
                            price = price,
                            description = description,
                            active = active,
                            rowNumber = rowNumber
                        )
                    }
                    .orEmpty()
                    .sortedWith(
                        compareBy<ServiceItem> {
                            if (it.rowNumber > 0L) 0 else 1
                        }.thenBy {
                            it.rowNumber
                        }.thenBy {
                            it.name.lowercase(Locale.ROOT)
                        }
                    )

                currentServices = updatedServices

                servicesAdapter.submitList(updatedServices)

                updateServiceSummary(updatedServices)
                updateEmptyState(updatedServices)
            }
    }

    private fun removeServicesListener() {
        servicesListener?.remove()
        servicesListener = null
    }

    private fun updateServiceSummary(items: List<ServiceItem>) {
        val total = items.size
        val active = items.count { it.active }
        val hidden = total - active

        tvServiceCount.text = total.toString()

        tvServiceListSubtitle.text = getString(
            R.string.services_summary,
            active,
            hidden
        )
    }

    private fun updateEmptyState(items: List<ServiceItem>) {
        if (items.isEmpty()) {
            rvServices.visibility = View.GONE
            layoutServicesEmpty.visibility = View.VISIBLE

            tvServicesEmptyMessage.setText(
                R.string.services_empty_message
            )
        } else {
            rvServices.visibility = View.VISIBLE
            layoutServicesEmpty.visibility = View.GONE
        }
    }

    // ---------------------------------------------------------
    // ADD / EDIT SERVICE
    // ---------------------------------------------------------

    private fun showServiceDialog(
        service: ServiceItem? = null
    ) {
        val context = requireContext()
        val isEditing = service != null

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL

            setPadding(
                dp(22),
                dp(8),
                dp(22),
                dp(8)
            )
        }

        val nameInput = createEditText(
            R.string.services_name_hint,
            InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        )

        nameInput.filters = arrayOf(
            InputFilter.LengthFilter(100)
        )

        addDialogLabel(
            container,
            R.string.services_name_label
        )

        container.addView(nameInput)

        val priceInput = createEditText(
            R.string.services_price_hint,
            InputType.TYPE_CLASS_NUMBER or
                    InputType.TYPE_NUMBER_FLAG_DECIMAL
        )

        addDialogLabel(
            container,
            R.string.services_price_label
        )

        container.addView(priceInput)

        val descriptionInput = createEditText(
            R.string.services_description_hint,
            InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE
        )

        descriptionInput.apply {
            minLines = 3
            maxLines = 5
            gravity = Gravity.TOP or Gravity.START

            filters = arrayOf(
                InputFilter.LengthFilter(500)
            )
        }

        addDialogLabel(
            container,
            R.string.services_description_label
        )

        container.addView(descriptionInput)

        val activeCheckbox = CheckBox(context).apply {
            setText(R.string.services_visible_checkbox)
            textSize = 13f
            setTextColor(DARK.toColorInt())

            isChecked = service?.active ?: true

            buttonTintList = ColorStateList.valueOf(
                BROWN.toColorInt()
            )

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(12)
            }
        }

        container.addView(activeCheckbox)

        if (service != null) {
            nameInput.setText(service.name)

            priceInput.setText(
                if (service.price % 1.0 == 0.0) {
                    service.price.toLong().toString()
                } else {
                    service.price.toString()
                }
            )

            descriptionInput.setText(service.description)
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle(
                if (isEditing) {
                    R.string.services_edit_title
                } else {
                    R.string.services_add_title
                }
            )
            .setView(container)
            .setNegativeButton(
                R.string.services_cancel,
                null
            )
            .setPositiveButton(
                if (isEditing) {
                    R.string.services_save_changes
                } else {
                    R.string.services_add
                },
                null
            )
            .create()

        dialog.show()

        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener {

                val name = nameInput.text.toString().trim()

                val rawPrice = priceInput.text
                    .toString()
                    .trim()
                    .replace("₱", "")
                    .replace(",", "")

                val price = rawPrice.toDoubleOrNull()

                val description = descriptionInput.text
                    .toString()
                    .trim()

                if (name.isBlank()) {
                    nameInput.error = getString(
                        R.string.services_name_required
                    )
                    nameInput.requestFocus()
                    return@setOnClickListener
                }

                if (name.length > 100) {
                    nameInput.error = getString(
                        R.string.services_name_too_long
                    )
                    nameInput.requestFocus()
                    return@setOnClickListener
                }

                if (
                    price == null ||
                    !price.isFinite() ||
                    price < 0.0
                ) {
                    priceInput.error = getString(
                        R.string.services_price_invalid
                    )
                    priceInput.requestFocus()
                    return@setOnClickListener
                }

                if (description.length > 500) {
                    descriptionInput.error = getString(
                        R.string.services_description_too_long
                    )
                    descriptionInput.requestFocus()
                    return@setOnClickListener
                }

                val duplicate = currentServices.any {
                    it.name.equals(name, ignoreCase = true) &&
                            it.documentId != service?.documentId
                }

                if (duplicate) {
                    nameInput.error = getString(
                        R.string.services_duplicate_name
                    )
                    nameInput.requestFocus()
                    return@setOnClickListener
                }

                saveService(
                    service = service,
                    name = name,
                    price = price,
                    description = description,
                    active = activeCheckbox.isChecked,
                    dialog = dialog
                )
            }
    }

    // ---------------------------------------------------------
    // DIALOG HELPERS
    // ---------------------------------------------------------

    private fun createEditText(
        @StringRes hintResId: Int,
        inputType: Int
    ): EditText {
        return EditText(requireContext()).apply {
            setHint(hintResId)
            this.inputType = inputType
            textSize = 14f

            setTextColor(DARK.toColorInt())
            setHintTextColor(MUTED.toColorInt())

            setPadding(
                dp(12),
                dp(10),
                dp(12),
                dp(10)
            )

            backgroundTintList = ColorStateList.valueOf(
                "#C9B9A9".toColorInt()
            )

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun addDialogLabel(
        container: LinearLayout,
        @StringRes labelResId: Int
    ) {
        val textView = TextView(requireContext()).apply {
            setText(labelResId)
            textSize = 12f
            setTextColor(DARK.toColorInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        container.addView(
            textView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(13)
                bottomMargin = dp(3)
            }
        )
    }

    // ---------------------------------------------------------
    // SAVE SERVICE
    // ---------------------------------------------------------

    private fun saveService(
        service: ServiceItem?,
        name: String,
        price: Double,
        description: String,
        active: Boolean,
        dialog: AlertDialog
    ) {
        val positiveButton = dialog.getButton(
            AlertDialog.BUTTON_POSITIVE
        )

        val negativeButton = dialog.getButton(
            AlertDialog.BUTTON_NEGATIVE
        )

        positiveButton.isEnabled = false
        negativeButton.isEnabled = false

        positiveButton.setText(
            R.string.services_saving
        )

        val data = hashMapOf<String, Any>(
            "name" to name,
            "pricePHP" to price,
            "description" to description,
            "active" to active
        )

        if (service != null) {

            data["rowNumber"] = service.rowNumber

            servicesCollection
                .document(service.documentId)
                .set(data, SetOptions.merge())
                .addOnSuccessListener {

                    if (!isAdded) return@addOnSuccessListener

                    dialog.dismiss()

                    showToast(
                        getString(R.string.services_updated)
                    )
                }
                .addOnFailureListener { error ->

                    if (!isAdded) return@addOnFailureListener

                    restoreSaveButton(dialog)

                    showToast(
                        getString(
                            R.string.services_save_error,
                            error.localizedMessage
                                ?: getString(R.string.services_unknown_error)
                        )
                    )
                }

        } else {

            servicesCollection
                .get()
                .addOnSuccessListener { snapshot ->

                    if (!isAdded) return@addOnSuccessListener

                    val lastRow = snapshot.documents
                        .mapNotNull { document ->
                            (
                                    document.get("rowNumber") as? Number
                                    )?.toLong()
                        }
                        .maxOrNull() ?: 1L

                    val nextRow = maxOf(lastRow, 1L) + 1L

                    val documentId = "r" +
                            String.format(
                                Locale.US,
                                "%08d",
                                nextRow
                            )

                    data["rowNumber"] = nextRow

                    servicesCollection
                        .document(documentId)
                        .set(data)
                        .addOnSuccessListener {

                            if (!isAdded) return@addOnSuccessListener

                            dialog.dismiss()

                            showToast(
                                getString(R.string.services_added)
                            )
                        }
                        .addOnFailureListener { error ->

                            if (!isAdded) return@addOnFailureListener

                            restoreSaveButton(dialog)

                            showToast(
                                getString(
                                    R.string.services_save_error,
                                    error.localizedMessage
                                        ?: getString(R.string.services_unknown_error)
                                )
                            )
                        }
                }
                .addOnFailureListener { error ->

                    if (!isAdded) return@addOnFailureListener

                    restoreSaveButton(dialog)

                    showToast(
                        getString(
                            R.string.services_save_error,
                            error.localizedMessage
                                ?: getString(R.string.services_unknown_error)
                        )
                    )
                }
        }
    }

    private fun restoreSaveButton(dialog: AlertDialog) {
        if (!dialog.isShowing) return

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
            isEnabled = true
            setText(R.string.services_try_again)
        }

        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
    }

    // ---------------------------------------------------------
    // DELETE SERVICE
    // ---------------------------------------------------------

    private fun confirmDeleteService(service: ServiceItem) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.services_delete_title)
            .setMessage(
                getString(
                    R.string.services_delete_message,
                    service.name
                )
            )
            .setNegativeButton(
                R.string.services_cancel,
                null
            )
            .setPositiveButton(
                R.string.services_delete
            ) { _, _ ->
                deleteService(service)
            }
            .show()
    }

    private fun deleteService(service: ServiceItem) {
        servicesCollection
            .document(service.documentId)
            .delete()
            .addOnSuccessListener {

                if (!isAdded) return@addOnSuccessListener

                showToast(
                    getString(R.string.services_deleted)
                )
            }
            .addOnFailureListener { error ->

                if (!isAdded) return@addOnFailureListener

                showToast(
                    getString(
                        R.string.services_delete_error,
                        error.localizedMessage
                            ?: getString(R.string.services_unknown_error)
                    )
                )
            }
    }

    // ---------------------------------------------------------
    // UTILITIES
    // ---------------------------------------------------------

    private fun dp(value: Int): Int {
        return (
                value * resources.displayMetrics.density
                ).toInt()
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
    // SERVICE MODEL
    // ---------------------------------------------------------

    private data class ServiceItem(
        val documentId: String,
        val name: String,
        val price: Double,
        val description: String,
        val active: Boolean,
        val rowNumber: Long
    )

    // ---------------------------------------------------------
    // RECYCLERVIEW ADAPTER
    // ---------------------------------------------------------

    private inner class ServicesAdapter(
        private val onEdit: (ServiceItem) -> Unit,
        private val onDelete: (ServiceItem) -> Unit
    ) : ListAdapter<ServiceItem, ServicesAdapter.ServiceViewHolder>(

        // DiffUtil is declared directly here.
        // No second companion object is needed.

        object : DiffUtil.ItemCallback<ServiceItem>() {

            override fun areItemsTheSame(
                oldItem: ServiceItem,
                newItem: ServiceItem
            ): Boolean {
                return oldItem.documentId == newItem.documentId
            }

            override fun areContentsTheSame(
                oldItem: ServiceItem,
                newItem: ServiceItem
            ): Boolean {
                return oldItem == newItem
            }
        }

    ) {

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): ServiceViewHolder {

            val itemView = layoutInflater.inflate(
                R.layout.item_service,
                parent,
                false
            )

            return ServiceViewHolder(itemView)
        }

        override fun onBindViewHolder(
            holder: ServiceViewHolder,
            position: Int
        ) {
            val service = getItem(position)

            holder.name.text = service.name

            holder.price.text = String.format(
                Locale.getDefault(),
                getString(R.string.services_price_format),
                service.price
            )

            holder.description.text = service.description
                .ifBlank {
                    getString(R.string.services_no_description)
                }

            holder.category.visibility = View.GONE

            if (service.active) {

                holder.status.setText(
                    R.string.services_visible_status
                )

                holder.status.setTextColor(
                    GREEN.toColorInt()
                )

                holder.statusDot.backgroundTintList =
                    ColorStateList.valueOf(
                        GREEN.toColorInt()
                    )

            } else {

                holder.status.setText(
                    R.string.services_hidden_status
                )

                holder.status.setTextColor(
                    MUTED.toColorInt()
                )

                holder.statusDot.backgroundTintList =
                    ColorStateList.valueOf(
                        MUTED.toColorInt()
                    )
            }

            holder.editButton.setOnClickListener {
                onEdit(service)
            }

            holder.deleteButton.setOnClickListener {
                onDelete(service)
            }
        }

        inner class ServiceViewHolder(
            itemView: View
        ) : RecyclerView.ViewHolder(itemView) {

            val name: TextView =
                itemView.findViewById(R.id.tvServiceName)

            val category: TextView =
                itemView.findViewById(R.id.tvServiceCategory)

            val price: TextView =
                itemView.findViewById(R.id.tvServicePrice)

            val description: TextView =
                itemView.findViewById(R.id.tvServiceDescription)

            val statusDot: View =
                itemView.findViewById(R.id.viewServiceStatusDot)

            val status: TextView =
                itemView.findViewById(R.id.tvServiceStatus)

            val editButton: Button =
                itemView.findViewById(R.id.btnEditService)

            val deleteButton: Button =
                itemView.findViewById(R.id.btnDeleteService)
        }
    }
}
