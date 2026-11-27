package com.example.zayugcuts.Fragment

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

import com.example.zayugcuts.MainActivity
import com.example.zayugcuts.R

import org.json.JSONArray
import org.json.JSONObject

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

class AvailabilityFragment :
    Fragment(R.layout.fragment_availability) {

    companion object {

        private const val TAG = "ZayugAvailability"

        private const val APPS_SCRIPT_URL =
            "https://script.google.com/macros/s/AKfycbzgPWj5Bcv6ngYQOZovHyn7Q--PUGLEqm_rJjzA7dZugcwhPMf3u6GOY_aG1yVOLLEQ/exec"

        private const val ACTION_GET_DATA = "getData"
        private const val ACTION_SAVE_WEEKLY = "saveWeeklySchedule"
        private const val ACTION_SAVE_AVAILABILITY = "saveAvailability"
        private const val ACTION_DELETE_AVAILABILITY = "deleteAvailability"

        private val DAYS = listOf(
            "Sunday",
            "Monday",
            "Tuesday",
            "Wednesday",
            "Thursday",
            "Friday",
            "Saturday"
        )

        private val AVAILABILITY_TYPES = listOf(
            "Blocked",
            "Day off",
            "Break",
            "Available",
            "Working hours",
            "Closed",
            "Unavailable"
        )

        private val MANILA_TIME_ZONE =
            TimeZone.getTimeZone("Asia/Manila")
    }

    // =====================================================
    // NETWORK
    // =====================================================

    private val networkExecutor =
        Executors.newSingleThreadExecutor()

    private val mainHandler =
        Handler(Looper.getMainLooper())

    private var isLoading = false
    private var isSaving = false

    // =====================================================
    // DATA MODELS
    // =====================================================

    private data class WeeklySchedule(
        val row: Int = 0,
        val day: String = "",
        val start: String = "",
        val end: String = "",
        val breakStart: String = "",
        val breakEnd: String = "",
        val closed: Boolean = false,
        val active: Boolean = true
    )

    private data class DateAvailability(
        val row: Int = 0,
        val date: String = "",
        val start: String = "",
        val end: String = "",
        val type: String = "Blocked",
        val notes: String = "",
        val active: Boolean = true
    )

    // =====================================================
    // DATA
    // =====================================================

    private var weeklySchedule: List<WeeklySchedule> =
        emptyList()

    private var availabilityEntries: List<DateAvailability> =
        emptyList()

    // =====================================================
    // XML VIEWS
    // =====================================================

    private var tvWeeklyDaysOpen: TextView? = null
    private var tvSpecialAvailabilityCount: TextView? = null
    private var tvWeeklyScheduleCount: TextView? = null
    private var tvAvailabilityListCount: TextView? = null

    private var rvWeeklySchedule: RecyclerView? = null
    private var rvAvailability: RecyclerView? = null

    private var layoutWeeklyScheduleEmpty: LinearLayout? = null
    private var layoutAvailabilityEmpty: LinearLayout? = null

    private var tvWeeklyScheduleEmptyMessage: TextView? = null
    private var tvAvailabilityEmptyMessage: TextView? = null

    private var btnAddAvailability: Button? = null
    private var btnEmptyAddAvailability: Button? = null

    // =====================================================
    // ADAPTERS
    // =====================================================

    private var weeklyAdapter: WeeklyScheduleAdapter? = null
    private var availabilityAdapter: AvailabilityAdapter? = null

    // =====================================================
    // MAIN ACTIVITY
    // =====================================================

    private val mainActivity: MainActivity?
        get() = activity as? MainActivity

    // =====================================================
    // FRAGMENT INITIALIZATION
    // =====================================================

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        initializeViews(view)
        initializeRecyclerViews()
        setupAddButtons()

        showLoadingState()
        loadAvailabilityData()
    }

    // =====================================================
    // INITIALIZE VIEWS
    // =====================================================

    private fun initializeViews(view: View) {

        tvWeeklyDaysOpen =
            view.findViewById(R.id.tvWeeklyDaysOpen)

        tvSpecialAvailabilityCount =
            view.findViewById(R.id.tvSpecialAvailabilityCount)

        tvWeeklyScheduleCount =
            view.findViewById(R.id.tvWeeklyScheduleCount)

        tvAvailabilityListCount =
            view.findViewById(R.id.tvAvailabilityListCount)

        rvWeeklySchedule =
            view.findViewById(R.id.rvWeeklySchedule)

        rvAvailability =
            view.findViewById(R.id.rvAvailability)

        layoutWeeklyScheduleEmpty =
            view.findViewById(R.id.layoutWeeklyScheduleEmpty)

        layoutAvailabilityEmpty =
            view.findViewById(R.id.layoutAvailabilityEmpty)

        tvWeeklyScheduleEmptyMessage =
            view.findViewById(R.id.tvWeeklyScheduleEmptyMessage)

        tvAvailabilityEmptyMessage =
            view.findViewById(R.id.tvAvailabilityEmptyMessage)

        btnAddAvailability =
            view.findViewById(R.id.btnAddAvailability)

        btnEmptyAddAvailability =
            view.findViewById(R.id.btnEmptyAddAvailability)
    }

    // =====================================================
    // INITIALIZE RECYCLER VIEWS
    // =====================================================

    private fun initializeRecyclerViews() {

        weeklyAdapter = WeeklyScheduleAdapter(
            onEdit = { schedule ->
                showWeeklyScheduleDialog(schedule)
            }
        )

        availabilityAdapter = AvailabilityAdapter(
            onEdit = { entry ->
                showAvailabilityDialog(entry)
            },
            onDelete = { entry ->
                confirmDeleteAvailability(entry)
            }
        )

        rvWeeklySchedule?.apply {

            layoutManager = LinearLayoutManager(
                requireContext()
            )

            adapter = weeklyAdapter

            isNestedScrollingEnabled = false
        }

        rvAvailability?.apply {

            layoutManager = LinearLayoutManager(
                requireContext()
            )

            adapter = availabilityAdapter

            isNestedScrollingEnabled = false
        }
    }

    // =====================================================
    // ADD BUTTONS
    // =====================================================

    private fun setupAddButtons() {

        btnAddAvailability?.setOnClickListener {
            showAvailabilityDialog(null)
        }

        btnEmptyAddAvailability?.setOnClickListener {
            showAvailabilityDialog(null)
        }
    }

    // =====================================================
    // LOAD AVAILABILITY DATA
    // =====================================================

    private fun loadAvailabilityData() {

        if (isLoading || isSaving) return

        val token = mainActivity
            ?.getAppsScriptOwnerToken()
            .orEmpty()

        if (token.isBlank()) {

            showErrorState(
                "Owner session unavailable. Please sign in again."
            )

            Log.e(
                TAG,
                "Apps Script owner token is empty."
            )

            return
        }

        isLoading = true

        showLoadingState()

        executeApiRequest(
            action = ACTION_GET_DATA,
            onSuccess = { response ->

                isLoading = false

                val data = response.optJSONObject("data")
                    ?: response.optJSONObject("result")
                    ?: response

                val weeklyArray =
                    data.optJSONArray("weeklySchedule")

                val availabilityArray =
                    data.optJSONArray("availability")

                if (
                    weeklyArray == null ||
                    availabilityArray == null
                ) {

                    Log.e(
                        TAG,
                        "The backend did not return weeklySchedule and availability."
                    )

                    showErrorState(
                        "The server returned incomplete availability data."
                    )

                    return@executeApiRequest
                }

                weeklySchedule =
                    parseWeeklySchedule(weeklyArray)

                availabilityEntries =
                    parseAvailability(availabilityArray)

                updateDashboard()
                updateWeeklyList()
                updateAvailabilityList()

                Log.d(
                    TAG,
                    "Availability loaded. Weekly days: ${weeklySchedule.size}, Special entries: ${availabilityEntries.size}"
                )
            },
            onError = { error ->

                isLoading = false

                Log.e(
                    TAG,
                    "Unable to load availability data.",
                    error
                )

                showErrorState(
                    error.message
                        ?: "Unable to load availability data."
                )
            }
        )
    }

    // =====================================================
    // PARSE WEEKLY SCHEDULE
    // =====================================================

    private fun parseWeeklySchedule(
        array: JSONArray
    ): List<WeeklySchedule> {

        val result = mutableListOf<WeeklySchedule>()

        for (index in 0 until array.length()) {

            val item = array.optJSONObject(index) ?: continue

            result.add(
                WeeklySchedule(

                    row = item.optInt("row", 0),

                    day = item.optString("day", ""),

                    start = item.optString("start", ""),

                    end = item.optString("end", ""),

                    breakStart =
                        item.optString("breakStart", ""),

                    breakEnd =
                        item.optString("breakEnd", ""),

                    closed =
                        item.optBoolean("closed", false),

                    active =
                        item.optBoolean("active", true)
                )
            )
        }

        return result.sortedBy {
            DAYS.indexOf(it.day)
                .let { index ->
                    if (index < 0) 99 else index
                }
        }
    }

    // =====================================================
    // PARSE DATE AVAILABILITY
    // =====================================================

    private fun parseAvailability(
        array: JSONArray
    ): List<DateAvailability> {

        val result = mutableListOf<DateAvailability>()

        for (index in 0 until array.length()) {

            val item = array.optJSONObject(index) ?: continue

            result.add(
                DateAvailability(

                    row = item.optInt("row", 0),

                    date = item.optString("date", ""),

                    start = item.optString("start", ""),

                    end = item.optString("end", ""),

                    type = item.optString(
                        "type",
                        "Blocked"
                    ),

                    notes = item.optString("notes", ""),

                    active = item.optBoolean(
                        "active",
                        true
                    )
                )
            )
        }

        return result.sortedBy {
            it.date
        }
    }

    // =====================================================
    // UPDATE DASHBOARD COUNTS
    // =====================================================

    private fun updateDashboard() {

        val openDays = weeklySchedule.count {

            !it.closed && it.active
        }

        val specialCount = availabilityEntries.size

        tvWeeklyDaysOpen?.text =
            "$openDays / 7"

        tvSpecialAvailabilityCount?.text =
            specialCount.toString()

        tvWeeklyScheduleCount?.text =
            "$openDays days"

        tvAvailabilityListCount?.text =
            "$specialCount availability entries"
    }

    // =====================================================
    // UPDATE WEEKLY SCHEDULE LIST
    // =====================================================

    private fun updateWeeklyList() {

        val adapter = weeklyAdapter ?: return

        if (weeklySchedule.isEmpty()) {

            rvWeeklySchedule?.visibility = View.GONE

            layoutWeeklyScheduleEmpty?.visibility =
                View.VISIBLE

            tvWeeklyScheduleEmptyMessage?.text =
                "No weekly schedule was returned by the server."

            return
        }

        layoutWeeklyScheduleEmpty?.visibility =
            View.GONE

        rvWeeklySchedule?.visibility =
            View.VISIBLE

        adapter.submitItems(weeklySchedule)
    }

    // =====================================================
    // UPDATE SPECIAL AVAILABILITY LIST
    // =====================================================

    private fun updateAvailabilityList() {

        val adapter = availabilityAdapter ?: return

        if (availabilityEntries.isEmpty()) {

            rvAvailability?.visibility = View.GONE

            layoutAvailabilityEmpty?.visibility =
                View.VISIBLE

            tvAvailabilityEmptyMessage?.text =
                "Add a day off, break, blocked date, or additional working hours."

            return
        }

        layoutAvailabilityEmpty?.visibility =
            View.GONE

        rvAvailability?.visibility =
            View.VISIBLE

        adapter.submitItems(
            availabilityEntries.sortedByDescending {
                it.date
            }
        )
    }

    // =====================================================
    // LOADING STATE
    // =====================================================

    private fun showLoadingState() {

        rvWeeklySchedule?.visibility = View.GONE
        rvAvailability?.visibility = View.GONE

        layoutWeeklyScheduleEmpty?.visibility =
            View.VISIBLE

        layoutAvailabilityEmpty?.visibility =
            View.VISIBLE

        tvWeeklyScheduleEmptyMessage?.text =
            "Loading your weekly working hours..."

        tvAvailabilityEmptyMessage?.text =
            "Loading special availability entries..."
    }

    // =====================================================
    // ERROR STATE
    // =====================================================

    private fun showErrorState(message: String) {

        weeklySchedule = emptyList()
        availabilityEntries = emptyList()

        tvWeeklyDaysOpen?.text = "—"
        tvSpecialAvailabilityCount?.text = "—"
        tvWeeklyScheduleCount?.text = "Unavailable"
        tvAvailabilityListCount?.text = "Unavailable"

        rvWeeklySchedule?.visibility = View.GONE
        rvAvailability?.visibility = View.GONE

        layoutWeeklyScheduleEmpty?.visibility =
            View.VISIBLE

        layoutAvailabilityEmpty?.visibility =
            View.VISIBLE

        tvWeeklyScheduleEmptyMessage?.text = message
        tvAvailabilityEmptyMessage?.text = message
    }

    // =====================================================
    // WEEKLY SCHEDULE EDIT DIALOG
    // =====================================================

    private fun showWeeklyScheduleDialog(
        schedule: WeeklySchedule
    ) {

        val context = requireContext()

        val content = createDialogContent()

        val dayLabel = createLabel("Day of the week")

        val daySpinner = Spinner(context)

        val dayAdapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_item,
            DAYS
        ).apply {
            setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
            )
        }

        daySpinner.adapter = dayAdapter

        val selectedDayIndex = DAYS.indexOf(schedule.day)

        daySpinner.setSelection(
            if (selectedDayIndex >= 0) selectedDayIndex else 0
        )

        content.addView(dayLabel)
        content.addView(daySpinner)

        val startInput = createTimeInput(
            "Opening time",
            normalizeTime(schedule.start)
        )

        val endInput = createTimeInput(
            "Closing time",
            normalizeTime(schedule.end)
        )

        val breakStartInput = createTimeInput(
            "Break start (optional)",
            normalizeTime(schedule.breakStart)
        )

        val breakEndInput = createTimeInput(
            "Break end (optional)",
            normalizeTime(schedule.breakEnd)
        )

        content.addView(startInput.first)
        content.addView(endInput.first)
        content.addView(breakStartInput.first)
        content.addView(breakEndInput.first)

        val closedCheckBox = CheckBox(context).apply {

            text = "Closed on this day"
            textSize = 13f
            setTextColor(Color.parseColor("#2C211A"))

            isChecked = schedule.closed

            setPadding(
                0,
                dp(8),
                0,
                dp(8)
            )
        }

        content.addView(closedCheckBox)

        fun updateClosedControls() {

            val enabled = !closedCheckBox.isChecked

            startInput.second.isEnabled = enabled
            endInput.second.isEnabled = enabled

            breakStartInput.second.isEnabled = enabled
            breakEndInput.second.isEnabled = enabled

            val alpha = if (enabled) 1f else 0.4f

            startInput.second.alpha = alpha
            endInput.second.alpha = alpha

            breakStartInput.second.alpha = alpha
            breakEndInput.second.alpha = alpha
        }

        closedCheckBox.setOnCheckedChangeListener { _, _ ->
            updateClosedControls()
        }

        updateClosedControls()

        val dialog = AlertDialog.Builder(context)
            .setTitle("Edit weekly working hours")
            .setView(wrapDialogContent(content))
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()

        dialog.setOnShowListener {

            dialog.getButton(
                AlertDialog.BUTTON_POSITIVE
            ).setOnClickListener {

                val day = daySpinner.selectedItem
                    ?.toString()
                    .orEmpty()

                val closed = closedCheckBox.isChecked

                val start = if (closed) {
                    ""
                } else {
                    normalizeTime(startInput.second.text.toString())
                }

                val end = if (closed) {
                    ""
                } else {
                    normalizeTime(endInput.second.text.toString())
                }

                val breakStart = if (closed) {
                    ""
                } else {
                    normalizeTime(
                        breakStartInput.second.text.toString()
                    )
                }

                val breakEnd = if (closed) {
                    ""
                } else {
                    normalizeTime(
                        breakEndInput.second.text.toString()
                    )
                }

                if (!closed) {

                    if (
                        !isValidTime(start) ||
                        !isValidTime(end)
                    ) {

                        showToast(
                            "Enter valid opening and closing times."
                        )

                        return@setOnClickListener
                    }

                    if (
                        timeToMinutes(start) >=
                        timeToMinutes(end)
                    ) {

                        showToast(
                            "Closing time must be later than opening time."
                        )

                        return@setOnClickListener
                    }

                    if (
                        breakStart.isNotBlank() !=
                        breakEnd.isNotBlank()
                    ) {

                        showToast(
                            "Enter both break times or leave both blank."
                        )

                        return@setOnClickListener
                    }

                    if (breakStart.isNotBlank()) {

                        if (
                            !isValidTime(breakStart) ||
                            !isValidTime(breakEnd)
                        ) {

                            showToast(
                                "Enter valid break times."
                            )

                            return@setOnClickListener
                        }

                        val breakStartMinutes =
                            timeToMinutes(breakStart)

                        val breakEndMinutes =
                            timeToMinutes(breakEnd)

                        if (
                            breakStartMinutes >= breakEndMinutes ||
                            breakStartMinutes < timeToMinutes(start) ||
                            breakEndMinutes > timeToMinutes(end)
                        ) {

                            showToast(
                                "The break must fit inside working hours."
                            )

                            return@setOnClickListener
                        }
                    }
                }

                val item = JSONObject()
                    .put("day", day)
                    .put("start", start)
                    .put("end", end)
                    .put("breakStart", breakStart)
                    .put("breakEnd", breakEnd)
                    .put("closed", closed)
                    .put("active", true)

                saveWeeklySchedule(item) {
                    dialog.dismiss()
                }
            }
        }

        dialog.show()
    }

    // =====================================================
    // SAVE WEEKLY SCHEDULE
    // =====================================================

    private fun saveWeeklySchedule(
        item: JSONObject,
        onSaved: () -> Unit
    ) {

        if (isSaving) return

        isSaving = true

        executeApiRequest(
            action = ACTION_SAVE_WEEKLY,
            item = item,
            onSuccess = { response ->

                isSaving = false

                showToast(
                    response.optString(
                        "message",
                        "Weekly working hours saved."
                    )
                )

                onSaved()

                loadAvailabilityData()
            },
            onError = { error ->

                isSaving = false

                Log.e(
                    TAG,
                    "Unable to save weekly schedule.",
                    error
                )

                showToast(
                    error.message
                        ?: "Unable to save weekly schedule."
                )
            }
        )
    }

    // =====================================================
    // ADD OR EDIT SPECIAL AVAILABILITY
    // =====================================================

    private fun showAvailabilityDialog(
        existing: DateAvailability?
    ) {

        val context = requireContext()

        val content = createDialogContent()

        var selectedDate = existing?.date
            ?.takeIf { it.isNotBlank() }
            ?: getTodayDate()

        val dateButton = TextView(context).apply {

            text = formatDisplayDate(selectedDate)

            textSize = 13f

            setTextColor(
                Color.parseColor("#68452F")
            )

            background = roundedBackground(
                "#F2E5D8",
                9f
            )

            setPadding(
                dp(13),
                dp(13),
                dp(13),
                dp(13)
            )

            gravity = Gravity.CENTER_VERTICAL

            isClickable = true
            isFocusable = true
        }

        val dateLabel = createLabel("Date")

        dateButton.setOnClickListener {

            showDatePicker(selectedDate) { selected ->

                selectedDate = selected
                dateButton.text =
                    formatDisplayDate(selectedDate)
            }
        }

        content.addView(dateLabel)
        content.addView(dateButton)

        // ---------------------------------------------
        // AVAILABILITY TYPE
        // ---------------------------------------------

        val typeLabel = createLabel("Availability type")

        val typeSpinner = Spinner(context)

        val typeAdapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_item,
            AVAILABILITY_TYPES
        ).apply {
            setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
            )
        }

        typeSpinner.adapter = typeAdapter

        val selectedTypeIndex =
            AVAILABILITY_TYPES.indexOf(existing?.type)

        typeSpinner.setSelection(
            if (selectedTypeIndex >= 0) selectedTypeIndex else 0
        )

        content.addView(typeLabel)
        content.addView(typeSpinner)

        // ---------------------------------------------
        // START AND END TIME
        // ---------------------------------------------

        val startInput = createTimeInput(
            "Start time (optional)",
            normalizeTime(existing?.start.orEmpty())
        )

        val endInput = createTimeInput(
            "End time (optional)",
            normalizeTime(existing?.end.orEmpty())
        )

        content.addView(startInput.first)
        content.addView(endInput.first)

        // ---------------------------------------------
        // NOTES
        // ---------------------------------------------

        val notesLabel = createLabel("Notes")

        val notesInput = EditText(context).apply {

            hint = "Add a reason or description..."
            setText(existing?.notes.orEmpty())

            textSize = 13f

            setTextColor(
                Color.parseColor("#2C211A")
            )

            setHintTextColor(
                Color.parseColor("#A3978B")
            )

            minLines = 2
            maxLines = 4

            gravity = Gravity.TOP

            inputType =
                android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE

            background = roundedBackground(
                "#FFFDF9",
                9f,
                "#E7DDD2"
            )

            setPadding(
                dp(12),
                dp(11),
                dp(12),
                dp(11)
            )
        }

        content.addView(notesLabel)
        content.addView(notesInput)

        // ---------------------------------------------
        // ACTIVE
        // ---------------------------------------------

        val activeCheckBox = CheckBox(context).apply {

            text = "Active availability entry"

            textSize = 13f

            setTextColor(
                Color.parseColor("#2C211A")
            )

            isChecked = existing?.active ?: true
        }

        content.addView(activeCheckBox)

        // ---------------------------------------------
        // DIALOG
        // ---------------------------------------------

        val dialog = AlertDialog.Builder(context)
            .setTitle(
                if (existing == null) {
                    "Add availability"
                } else {
                    "Edit availability"
                }
            )
            .setView(wrapDialogContent(content))
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()

        dialog.setOnShowListener {

            dialog.getButton(
                AlertDialog.BUTTON_POSITIVE
            ).setOnClickListener {

                val type = typeSpinner.selectedItem
                    ?.toString()
                    .orEmpty()

                val start = normalizeTime(
                    startInput.second.text.toString()
                )

                val end = normalizeTime(
                    endInput.second.text.toString()
                )

                val notes = notesInput.text.toString().trim()

                val active = activeCheckBox.isChecked

                val requiresTimeWindow =
                    type.equals("Available", true) ||
                            type.equals("Break", true) ||
                            type.equals("Working hours", true)

                if (
                    requiresTimeWindow &&
                    (
                            !isValidTime(start) ||
                                    !isValidTime(end)
                            )
                ) {

                    showToast(
                        "$type requires valid start and end times."
                    )

                    return@setOnClickListener
                }

                if (
                    start.isNotBlank() !=
                    end.isNotBlank()
                ) {

                    showToast(
                        "Enter both start and end times, or leave both blank."
                    )

                    return@setOnClickListener
                }

                if (start.isNotBlank()) {

                    if (
                        !isValidTime(start) ||
                        !isValidTime(end) ||
                        timeToMinutes(start) >= timeToMinutes(end)
                    ) {

                        showToast(
                            "Enter a valid time range. End time must be later."
                        )

                        return@setOnClickListener
                    }
                }

                if (!isValidDate(selectedDate)) {

                    showToast(
                        "Please select a valid date."
                    )

                    return@setOnClickListener
                }

                val item = JSONObject()
                    .put("row", existing?.row ?: 0)
                    .put("date", selectedDate)
                    .put("start", start)
                    .put("end", end)
                    .put("type", type)
                    .put("notes", notes)
                    .put("active", active)

                saveAvailability(item) {
                    dialog.dismiss()
                }
            }
        }

        dialog.show()
    }

    // =====================================================
    // SAVE SPECIAL AVAILABILITY
    // =====================================================

    private fun saveAvailability(
        item: JSONObject,
        onSaved: () -> Unit
    ) {

        if (isSaving) return

        isSaving = true

        executeApiRequest(
            action = ACTION_SAVE_AVAILABILITY,
            item = item,
            onSuccess = { response ->

                isSaving = false

                showToast(
                    response.optString(
                        "message",
                        "Availability saved successfully."
                    )
                )

                onSaved()

                loadAvailabilityData()
            },
            onError = { error ->

                isSaving = false

                Log.e(
                    TAG,
                    "Unable to save availability.",
                    error
                )

                showToast(
                    error.message
                        ?: "Unable to save availability."
                )
            }
        )
    }

    // =====================================================
    // DELETE CONFIRMATION
    // =====================================================

    private fun confirmDeleteAvailability(
        entry: DateAvailability
    ) {

        AlertDialog.Builder(requireContext())
            .setTitle("Remove availability")
            .setMessage(
                "Remove the ${entry.type.lowercase(Locale.ROOT)} entry for ${formatDisplayDate(entry.date)}?"
            )
            .setNegativeButton("Keep", null)
            .setPositiveButton("Remove") { _, _ ->

                deleteAvailability(entry)
            }
            .show()
    }

    // =====================================================
    // DELETE AVAILABILITY
    // =====================================================

    private fun deleteAvailability(
        entry: DateAvailability
    ) {

        if (entry.row < 2) {

            showToast(
                "This entry has an invalid record number. Refresh the list."
            )

            return
        }

        if (isSaving) return

        isSaving = true

        executeApiRequest(
            action = ACTION_DELETE_AVAILABILITY,
            row = entry.row,
            onSuccess = { response ->

                isSaving = false

                showToast(
                    response.optString(
                        "message",
                        "Availability removed successfully."
                    )
                )

                loadAvailabilityData()
            },
            onError = { error ->

                isSaving = false

                Log.e(
                    TAG,
                    "Unable to delete availability.",
                    error
                )

                showToast(
                    error.message
                        ?: "Unable to delete availability."
                )
            }
        )
    }

    // =====================================================
    // API REQUEST EXECUTOR
    // =====================================================

    private fun executeApiRequest(
        action: String,
        item: JSONObject? = null,
        row: Int? = null,
        onSuccess: (JSONObject) -> Unit,
        onError: (Exception) -> Unit
    ) {

        val token = mainActivity
            ?.getAppsScriptOwnerToken()
            .orEmpty()

        if (token.isBlank()) {

            onError(
                IllegalStateException(
                    "Your owner session has expired. Please sign in again."
                )
            )

            return
        }

        networkExecutor.execute {

            try {

                val request = JSONObject()
                    .put("action", action)
                    .put("token", token)

                if (item != null) {
                    request.put("item", item)
                }

                if (row != null) {
                    request.put("row", row)
                }

                val response = postAppsScript(request)

                if (
                    response.has("success") &&
                    !response.optBoolean("success", false)
                ) {

                    throw IllegalStateException(
                        response.optString(
                            "message",
                            response.optString(
                                "error",
                                "The server rejected the request."
                            )
                        )
                    )
                }

                mainHandler.post {

                    if (!isAdded || view == null) return@post

                    onSuccess(response)
                }

            } catch (exception: Exception) {

                Log.e(
                    TAG,
                    "Apps Script API request failed: $action",
                    exception
                )

                mainHandler.post {

                    if (!isAdded || view == null) return@post

                    onError(exception)
                }
            }
        }
    }

    // =====================================================
    // HTTP POST
    // =====================================================

    private fun postAppsScript(
        request: JSONObject
    ): JSONObject {

        val connection =
            (URL(APPS_SCRIPT_URL).openConnection() as HttpURLConnection)

        try {

            connection.requestMethod = "POST"

            connection.connectTimeout = 15000
            connection.readTimeout = 25000

            connection.doOutput = true
            connection.instanceFollowRedirects = true

            connection.setRequestProperty(
                "Content-Type",
                "application/json; charset=UTF-8"
            )

            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            val requestBytes =
                request.toString().toByteArray(Charsets.UTF_8)

            connection.outputStream.use { output ->

                output.write(requestBytes)
                output.flush()
            }

            val responseCode = connection.responseCode

            val responseStream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val responseText = responseStream
                ?.bufferedReader(Charsets.UTF_8)
                ?.use(BufferedReader::readText)
                .orEmpty()

            if (responseCode !in 200..299) {

                throw IllegalStateException(
                    "Apps Script HTTP $responseCode: " +
                            responseText.take(500)
                )
            }

            if (responseText.isBlank()) {

                throw IllegalStateException(
                    "The Apps Script server returned an empty response."
                )
            }

            return try {

                JSONObject(responseText)

            } catch (exception: Exception) {

                throw IllegalStateException(
                    "The Apps Script response was not valid JSON. " +
                            "Check the deployed doPost API.",
                    exception
                )
            }

        } finally {

            connection.disconnect()
        }
    }

    // =====================================================
    // WEEKLY SCHEDULE ADAPTER
    // =====================================================

    private inner class WeeklyScheduleAdapter(
        private val onEdit: (WeeklySchedule) -> Unit
    ) : RecyclerView.Adapter<WeeklyScheduleViewHolder>() {

        private var items: List<WeeklySchedule> = emptyList()

        fun submitItems(newItems: List<WeeklySchedule>) {

            items = newItems.toList()

            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): WeeklyScheduleViewHolder {

            val context = parent.context

            val card = createListCard(context)

            val content = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val day = createText(
                context,
                14f,
                "#2C211A",
                true
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val status = createText(
                context,
                9f,
                "#2F7757",
                true
            ).apply {
                background = roundedBackground(
                    "#E3F1E8",
                    20f
                )
                setPadding(
                    dp(8),
                    dp(5),
                    dp(8),
                    dp(5)
                )
            }

            header.addView(day)
            header.addView(status)

            val hours = createText(
                context,
                12f,
                "#68452F",
                true
            )

            val breakText = createText(
                context,
                10f,
                "#82756A"
            )

            content.addView(header)

            content.addView(
                hours,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(7)
                }
            )

            content.addView(
                breakText,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(4)
                }
            )

            val editButton = createActionText(
                context,
                "Edit hours"
            )

            card.addView(content)

            card.addView(
                editButton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(8)
                }
            )

            return WeeklyScheduleViewHolder(
                card,
                day,
                status,
                hours,
                breakText,
                editButton
            )
        }

        override fun onBindViewHolder(
            holder: WeeklyScheduleViewHolder,
            position: Int
        ) {

            val schedule = items[position]

            holder.day.text = schedule.day

            val isOpen =
                !schedule.closed && schedule.active

            holder.status.text = when {
                !schedule.active -> "INACTIVE"
                schedule.closed -> "CLOSED"
                else -> "OPEN"
            }

            val statusColor = when {
                !schedule.active -> "#82756A"
                schedule.closed -> "#A63D36"
                else -> "#2F7757"
            }

            val statusBackground = when {
                !schedule.active -> "#EFE5DA"
                schedule.closed -> "#FCE9E7"
                else -> "#E3F1E8"
            }

            holder.status.setTextColor(
                Color.parseColor(statusColor)
            )

            holder.status.background =
                roundedBackground(
                    statusBackground,
                    20f
                )

            holder.hours.text = when {

                !schedule.active ->
                    "Schedule disabled"

                schedule.closed ->
                    "Closed for the entire day"

                else ->
                    "${formatTime(schedule.start)} – ${formatTime(schedule.end)}"
            }

            holder.breakText.text = if (
                schedule.breakStart.isNotBlank() &&
                schedule.breakEnd.isNotBlank() &&
                isOpen
            ) {
                "Break: ${formatTime(schedule.breakStart)} – ${formatTime(schedule.breakEnd)}"
            } else {
                "No recurring break"
            }

            holder.editButton.setOnClickListener {
                onEdit(schedule)
            }

            holder.root.setOnClickListener {
                onEdit(schedule)
            }
        }

        override fun getItemCount(): Int {
            return items.size
        }
    }

    private class WeeklyScheduleViewHolder(
        val root: LinearLayout,
        val day: TextView,
        val status: TextView,
        val hours: TextView,
        val breakText: TextView,
        val editButton: TextView
    ) : RecyclerView.ViewHolder(root)

    // =====================================================
    // SPECIAL AVAILABILITY ADAPTER
    // =====================================================

    private inner class AvailabilityAdapter(
        private val onEdit: (DateAvailability) -> Unit,
        private val onDelete: (DateAvailability) -> Unit
    ) : RecyclerView.Adapter<AvailabilityViewHolder>() {

        private var items: List<DateAvailability> = emptyList()

        fun submitItems(newItems: List<DateAvailability>) {

            items = newItems.toList()

            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): AvailabilityViewHolder {

            val context = parent.context

            val card = createListCard(context)

            val content = LinearLayout(context).apply {

                orientation = LinearLayout.VERTICAL

                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val header = LinearLayout(context).apply {

                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val dateType = createText(
                context,
                13f,
                "#2C211A",
                true
            ).apply {

                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val status = createText(
                context,
                9f,
                "#2F7757",
                true
            ).apply {

                background = roundedBackground(
                    "#E3F1E8",
                    20f
                )

                setPadding(
                    dp(8),
                    dp(5),
                    dp(8),
                    dp(5)
                )
            }

            header.addView(dateType)
            header.addView(status)

            val time = createText(
                context,
                11f,
                "#68452F"
            )

            val notes = createText(
                context,
                10f,
                "#82756A"
            )

            content.addView(header)

            content.addView(
                time,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(6)
                }
            )

            content.addView(
                notes,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(5)
                }
            )

            val actions = LinearLayout(context).apply {

                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val editButton = createActionText(
                context,
                "Edit"
            )

            val deleteButton = createActionText(
                context,
                "Remove",
                "#A63D36"
            )

            actions.addView(editButton)

            actions.addView(
                deleteButton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(12)
                }
            )

            val rightSide = LinearLayout(context).apply {

                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }

            rightSide.addView(actions)

            card.addView(content)

            card.addView(
                rightSide,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(7)
                }
            )

            return AvailabilityViewHolder(
                card,
                dateType,
                status,
                time,
                notes,
                editButton,
                deleteButton
            )
        }

        override fun onBindViewHolder(
            holder: AvailabilityViewHolder,
            position: Int
        ) {

            val entry = items[position]

            holder.dateType.text =
                "${formatDisplayDate(entry.date)} · ${entry.type}"

            holder.status.text =
                if (entry.active) "ACTIVE" else "INACTIVE"

            holder.status.setTextColor(
                Color.parseColor(
                    if (entry.active) "#2F7757" else "#82756A"
                )
            )

            holder.status.background =
                roundedBackground(
                    if (entry.active) "#E3F1E8" else "#EFE5DA",
                    20f
                )

            holder.time.text = if (
                entry.start.isNotBlank() &&
                entry.end.isNotBlank()
            ) {
                "${formatTime(entry.start)} – ${formatTime(entry.end)}"
            } else {
                "Full-day entry"
            }

            holder.notes.text =
                entry.notes.ifBlank {
                    "No additional notes."
                }

            holder.editButton.setOnClickListener {
                onEdit(entry)
            }

            holder.deleteButton.setOnClickListener {
                onDelete(entry)
            }

            holder.root.setOnClickListener {
                onEdit(entry)
            }
        }

        override fun getItemCount(): Int {
            return items.size
        }
    }

    private class AvailabilityViewHolder(
        val root: LinearLayout,
        val dateType: TextView,
        val status: TextView,
        val time: TextView,
        val notes: TextView,
        val editButton: TextView,
        val deleteButton: TextView
    ) : RecyclerView.ViewHolder(root)

    // =====================================================
    // DIALOG LAYOUT HELPERS
    // =====================================================

    private fun createDialogContent(): LinearLayout {

        return LinearLayout(requireContext()).apply {

            orientation = LinearLayout.VERTICAL

            setPadding(
                dp(20),
                dp(8),
                dp(20),
                dp(8)
            )
        }
    }

    private fun wrapDialogContent(
        content: View
    ): View {

        return android.widget.ScrollView(requireContext()).apply {

            isFillViewport = true

            addView(content)
        }
    }

    private fun createLabel(
        text: String
    ): TextView {

        return TextView(requireContext()).apply {

            this.text = text

            setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                12f
            )

            setTextColor(
                Color.parseColor("#68452F")
            )

            setTypeface(
                null,
                Typeface.BOLD
            )

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(12)
                bottomMargin = dp(6)
            }
        }
    }

    private fun createTimeInput(
        label: String,
        initialValue: String
    ): Pair<LinearLayout, EditText> {

        val context = requireContext()

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val title = createLabel(label)

        val input = EditText(context).apply {

            setText(initialValue)

            hint = "Select time"

            textSize = 13f

            setTextColor(
                Color.parseColor("#2C211A")
            )

            setHintTextColor(
                Color.parseColor("#A3978B")
            )

            isFocusable = false
            isClickable = true
            isLongClickable = false

            background = roundedBackground(
                "#FFFDF9",
                9f,
                "#E7DDD2"
            )

            setPadding(
                dp(12),
                dp(11),
                dp(12),
                dp(11)
            )

            setOnClickListener {

                showTimePicker(this)
            }
        }

        container.addView(title)

        container.addView(
            input,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        container.layoutParams =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )

        return Pair(container, input)
    }

    // =====================================================
    // DATE PICKER
    // =====================================================

    private fun showDatePicker(
        initialDate: String,
        onSelected: (String) -> Unit
    ) {

        val calendar = parseDateCalendar(initialDate)
            ?: createManilaCalendar()

        DatePickerDialog(
            requireContext(),
            { _, year, month, day ->

                val result = String.format(
                    Locale.US,
                    "%04d-%02d-%02d",
                    year,
                    month + 1,
                    day
                )

                onSelected(result)
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    // =====================================================
    // TIME PICKER
    // =====================================================

    private fun showTimePicker(
        input: EditText
    ) {

        val time = parseTimeParts(
            input.text.toString()
        )

        TimePickerDialog(
            requireContext(),
            { _, hour, minute ->

                input.setText(
                    String.format(
                        Locale.US,
                        "%02d:%02d",
                        hour,
                        minute
                    )
                )
            },
            time.first,
            time.second,
            true
        ).show()
    }

    // =====================================================
    // TIME HELPERS
    // =====================================================

    private fun parseTimeParts(
        value: String
    ): Pair<Int, Int> {

        val normalized = normalizeTime(value)

        if (!isValidTime(normalized)) {
            return Pair(9, 0)
        }

        val parts = normalized.split(":")

        return Pair(
            parts[0].toInt(),
            parts[1].toInt()
        )
    }

    private fun normalizeTime(value: String): String {

        val text = value.trim()

        val match = Regex(
            "^(\\d{1,2}):(\\d{2})\\s*(AM|PM)?$",
            RegexOption.IGNORE_CASE
        ).matchEntire(text) ?: return text

        var hour = match.groupValues[1].toIntOrNull()
            ?: return text

        val minute = match.groupValues[2].toIntOrNull()
            ?: return text

        val period = match.groupValues[3]
            .uppercase(Locale.ROOT)

        if (period == "PM" && hour < 12) {
            hour += 12
        }

        if (period == "AM" && hour == 12) {
            hour = 0
        }

        if (
            hour !in 0..23 ||
            minute !in 0..59
        ) {
            return text
        }

        return String.format(
            Locale.US,
            "%02d:%02d",
            hour,
            minute
        )
    }

    private fun isValidTime(value: String): Boolean {

        return Regex(
            "^([01]\\d|2[0-3]):[0-5]\\d$"
        ).matches(value)
    }

    private fun timeToMinutes(value: String): Int {

        if (!isValidTime(value)) return -1

        val parts = value.split(":")

        return parts[0].toInt() * 60 +
                parts[1].toInt()
    }

    private fun formatTime(value: String): String {

        if (value.isBlank()) return "Not set"

        val normalized = normalizeTime(value)

        if (!isValidTime(normalized)) {
            return value
        }

        return try {

            val parser = SimpleDateFormat(
                "HH:mm",
                Locale.US
            )

            val parsed = parser.parse(normalized)
                ?: return value

            SimpleDateFormat(
                "h:mm a",
                Locale.US
            ).format(parsed)

        } catch (_: Exception) {

            value
        }
    }

    // =====================================================
    // DATE HELPERS
    // =====================================================

    private fun getTodayDate(): String {

        return SimpleDateFormat(
            "yyyy-MM-dd",
            Locale.US
        ).apply {
            timeZone = MANILA_TIME_ZONE
        }.format(Date())
    }

    private fun formatDisplayDate(
        date: String
    ): String {

        val calendar = parseDateCalendar(date)
            ?: return date

        return SimpleDateFormat(
            "EEE, MMM d, yyyy",
            Locale.US
        ).apply {
            timeZone = MANILA_TIME_ZONE
        }.format(calendar.time)
    }

    private fun isValidDate(value: String): Boolean {

        return try {

            val parser = SimpleDateFormat(
                "yyyy-MM-dd",
                Locale.US
            ).apply {

                isLenient = false

                timeZone = MANILA_TIME_ZONE
            }

            parser.parse(value) != null

        } catch (_: Exception) {

            false
        }
    }

    private fun parseDateCalendar(
        value: String
    ): Calendar? {

        return try {

            val parser = SimpleDateFormat(
                "yyyy-MM-dd",
                Locale.US
            ).apply {

                isLenient = false

                timeZone = MANILA_TIME_ZONE
            }

            val date = parser.parse(value)
                ?: return null

            Calendar.getInstance(
                MANILA_TIME_ZONE,
                Locale.US
            ).apply {
                time = date
            }

        } catch (_: Exception) {

            null
        }
    }

    private fun createManilaCalendar(): Calendar {

        return Calendar.getInstance(
            MANILA_TIME_ZONE,
            Locale.US
        )
    }

    // =====================================================
    // CARD AND TEXT HELPERS
    // =====================================================

    private fun createListCard(
        context: android.content.Context
    ): LinearLayout {

        return LinearLayout(context).apply {

            orientation = LinearLayout.HORIZONTAL

            gravity = Gravity.CENTER_VERTICAL

            background = roundedBackground(
                "#FFFDF9",
                13f,
                "#EFE7DF"
            )

            setPadding(
                dp(13),
                dp(13),
                dp(13),
                dp(13)
            )

            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(9)
            }
        }
    }

    private fun createText(
        context: android.content.Context,
        size: Float,
        color: String,
        bold: Boolean = false
    ): TextView {

        return TextView(context).apply {

            setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                size
            )

            setTextColor(
                Color.parseColor(color)
            )

            if (bold) {
                setTypeface(null, Typeface.BOLD)
            }

            gravity = Gravity.CENTER_VERTICAL
        }
    }

    private fun createActionText(
        context: android.content.Context,
        text: String,
        color: String = "#68452F"
    ): TextView {

        return TextView(context).apply {

            this.text = text

            setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                11f
            )

            setTypeface(
                null,
                Typeface.BOLD
            )

            setTextColor(
                Color.parseColor(color)
            )

            gravity = Gravity.CENTER

            background = roundedBackground(
                "#F2E5D8",
                9f
            )

            setPadding(
                dp(10),
                dp(9),
                dp(10),
                dp(9)
            )

            isClickable = true
            isFocusable = true
        }
    }

    private fun roundedBackground(
        color: String,
        radius: Float,
        strokeColor: String? = null
    ): GradientDrawable {

        return GradientDrawable().apply {

            setColor(
                Color.parseColor(color)
            )

            cornerRadius = dp(radius).toFloat()

            if (strokeColor != null) {

                setStroke(
                    dp(1),
                    Color.parseColor(strokeColor)
                )
            }
        }
    }

    private fun dp(value: Int): Int {

        return (
                value * resources.displayMetrics.density
                ).toInt()
    }

    private fun dp(value: Float): Int {

        return (
                value * resources.displayMetrics.density
                ).toInt()
    }

    // =====================================================
    // TOAST
    // =====================================================

    private fun showToast(message: String) {

        if (!isAdded) return

        Toast.makeText(
            requireContext(),
            message,
            Toast.LENGTH_LONG
        ).show()
    }

    // =====================================================
    // FRAGMENT CLEANUP
    // =====================================================

    override fun onDestroyView() {

        rvWeeklySchedule?.adapter = null
        rvAvailability?.adapter = null

        weeklyAdapter = null
        availabilityAdapter = null

        tvWeeklyDaysOpen = null
        tvSpecialAvailabilityCount = null
        tvWeeklyScheduleCount = null
        tvAvailabilityListCount = null

        rvWeeklySchedule = null
        rvAvailability = null

        layoutWeeklyScheduleEmpty = null
        layoutAvailabilityEmpty = null

        tvWeeklyScheduleEmptyMessage = null
        tvAvailabilityEmptyMessage = null

        btnAddAvailability = null
        btnEmptyAddAvailability = null

        super.onDestroyView()
    }

    override fun onDestroy() {

        networkExecutor.shutdownNow()

        super.onDestroy()
    }
}
