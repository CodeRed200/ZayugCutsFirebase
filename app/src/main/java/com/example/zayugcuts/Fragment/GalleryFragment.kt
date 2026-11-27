
package com.example.zayugcuts.Fragment

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.zayugcuts.MainActivity
import com.example.zayugcuts.R
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class GalleryFragment : Fragment(R.layout.fragment_gallery) {

    private lateinit var db: FirebaseFirestore

    private lateinit var tvTotalCount: TextView
    private lateinit var tvPhotoCount: TextView
    private lateinit var tvVideoCount: TextView

    private lateinit var btnAddPhoto: Button
    private lateinit var btnAddVideo: Button

    private lateinit var tabPhotos: TextView
    private lateinit var tabVideos: TextView

    private lateinit var rvGallery: RecyclerView
    private lateinit var emptyLayout: LinearLayout
    private lateinit var emptyIcon: TextView
    private lateinit var emptyTitle: TextView
    private lateinit var emptyMessage: TextView
    private lateinit var emptyAction: Button
    private lateinit var progressGallery: ProgressBar

    private var galleryListener: com.google.firebase.firestore.ListenerRegistration? = null

    private val galleryItems = mutableListOf<GalleryMedia>()
    private var showingVideos = false

    private lateinit var galleryAdapter: GalleryAdapter

    private enum class MediaType {
        PHOTO,
        VIDEO
    }

    private data class GalleryMedia(
        val documentId: String,
        val rowNumber: Long,
        val title: String,
        val description: String,
        val category: String,
        val imageUrl: String,
        val videoUrl: String,
        val active: Boolean
    ) {
        val isVideo: Boolean
            get() = videoUrl.isNotBlank() ||
                    category.equals("Video", ignoreCase = true)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val mainActivity = activity as? MainActivity

        if (mainActivity == null) {
            Toast.makeText(
                requireContext(),
                "Unable to connect to the owner dashboard.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        db = mainActivity.getFirestoreInstance()

        initializeViews(view)
        setupRecyclerView()
        setupButtons()
        setupTabs()
        loadGallery()
    }

    private fun initializeViews(view: View) {
        tvTotalCount = view.findViewById(R.id.tvGalleryTotalCount)
        tvPhotoCount = view.findViewById(R.id.tvGalleryPhotoCount)
        tvVideoCount = view.findViewById(R.id.tvGalleryVideoCount)

        btnAddPhoto = view.findViewById(R.id.btnAddPhoto)
        btnAddVideo = view.findViewById(R.id.btnAddVideo)

        tabPhotos = view.findViewById(R.id.tabGalleryPhotos)
        tabVideos = view.findViewById(R.id.tabGalleryVideos)

        rvGallery = view.findViewById(R.id.rvGallery)
        emptyLayout = view.findViewById(R.id.layoutGalleryEmpty)

        emptyIcon = view.findViewById(R.id.tvGalleryEmptyIcon)
        emptyTitle = view.findViewById(R.id.tvGalleryEmptyTitle)
        emptyMessage = view.findViewById(R.id.tvGalleryEmptyMessage)
        emptyAction = view.findViewById(R.id.btnGalleryEmptyAction)

        progressGallery = view.findViewById(R.id.progressGallery)
    }

    private fun setupRecyclerView() {
        galleryAdapter = GalleryAdapter(
            onEdit = { item ->
                showGalleryEditor(
                    existing = item,
                    mediaType = if (item.isVideo) MediaType.VIDEO else MediaType.PHOTO
                )
            },
            onDelete = { item ->
                confirmDelete(item)
            },
            onOpen = { item ->
                openMedia(item)
            }
        )

        rvGallery.layoutManager = LinearLayoutManager(requireContext())
        rvGallery.adapter = galleryAdapter
        rvGallery.setHasFixedSize(false)
    }

    private fun setupButtons() {
        btnAddPhoto.setOnClickListener {
            showGalleryEditor(
                existing = null,
                mediaType = MediaType.PHOTO
            )
        }

        btnAddVideo.setOnClickListener {
            showGalleryEditor(
                existing = null,
                mediaType = MediaType.VIDEO
            )
        }

        emptyAction.setOnClickListener {
            showGalleryEditor(
                existing = null,
                mediaType = if (showingVideos) MediaType.VIDEO else MediaType.PHOTO
            )
        }
    }

    private fun setupTabs() {
        tabPhotos.setOnClickListener {
            showingVideos = false
            updateTabs()
            updateGalleryList()
        }

        tabVideos.setOnClickListener {
            showingVideos = true
            updateTabs()
            updateGalleryList()
        }

        updateTabs()
    }

    private fun updateTabs() {
        tabPhotos.setBackgroundColor(
            if (!showingVideos) Color.parseColor("#68452F") else Color.TRANSPARENT
        )
        tabPhotos.setTextColor(
            if (!showingVideos) Color.WHITE else Color.parseColor("#82756A")
        )

        tabVideos.setBackgroundColor(
            if (showingVideos) Color.parseColor("#68452F") else Color.TRANSPARENT
        )
        tabVideos.setTextColor(
            if (showingVideos) Color.WHITE else Color.parseColor("#82756A")
        )
    }

    // ---------------------------------------------------------
    // FIRESTORE
    // ---------------------------------------------------------

    private fun loadGallery() {
        progressGallery.visibility = View.VISIBLE
        emptyLayout.visibility = View.GONE
        rvGallery.visibility = View.GONE

        galleryListener?.remove()

        galleryListener = db.collection("gallery")
            .addSnapshotListener { snapshot: QuerySnapshot?,
                                   error: FirebaseFirestoreException? ->

                if (!isAdded || view == null) return@addSnapshotListener

                progressGallery.visibility = View.GONE

                if (error != null) {
                    Toast.makeText(
                        requireContext(),
                        "Unable to load gallery: ${error.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()

                    updateGalleryList()
                    return@addSnapshotListener
                }

                if (snapshot == null) return@addSnapshotListener

                galleryItems.clear()

                for (document in snapshot.documents) {
                    val title = document.getString("title").orEmpty()

                    val imageUrl = document.getString("imageUrl").orEmpty()
                    val videoUrl = document.getString("videoUrl").orEmpty()
                    val category = document.getString("category").orEmpty()

                    if (title.isBlank()) continue

                    galleryItems.add(
                        GalleryMedia(
                            documentId = document.id,
                            rowNumber = document.getLong("rowNumber") ?: 0L,
                            title = title,
                            description = document.getString("description").orEmpty(),
                            category = category,
                            imageUrl = imageUrl,
                            videoUrl = videoUrl,
                            active = document.getBoolean("active") ?: true
                        )
                    )
                }

                galleryItems.sortByDescending { it.rowNumber }

                updateGalleryCounts()
                updateGalleryList()
            }
    }

    private fun updateGalleryCounts() {
        val total = galleryItems.size
        val photos = galleryItems.count { !it.isVideo }
        val videos = galleryItems.count { it.isVideo }

        tvTotalCount.text = total.toString()
        tvPhotoCount.text = "$photos Photos"
        tvVideoCount.text = "$videos Videos"
    }

    private fun updateGalleryList() {
        val filteredItems = galleryItems.filter {
            if (showingVideos) it.isVideo else !it.isVideo
        }

        galleryAdapter.submitList(filteredItems)

        if (filteredItems.isEmpty()) {
            rvGallery.visibility = View.GONE
            emptyLayout.visibility = View.VISIBLE

            if (showingVideos) {
                emptyIcon.text = "▶"
                emptyTitle.text = "No videos yet"
                emptyMessage.text =
                    "Add your first YouTube or Google Drive video."
                emptyAction.text = "+ Add Video"
            } else {
                emptyIcon.text = "▧"
                emptyTitle.text = "No photos yet"
                emptyMessage.text =
                    "Add your first photo to showcase your work."
                emptyAction.text = "+ Add Photo"
            }
        } else {
            emptyLayout.visibility = View.GONE
            rvGallery.visibility = View.VISIBLE
        }

        updateGalleryCounts()
    }

    // ---------------------------------------------------------
    // ADD / EDIT GALLERY ITEM
    // ---------------------------------------------------------

    private fun showGalleryEditor(
        existing: GalleryMedia?,
        mediaType: MediaType
    ) {
        val context = requireContext()

        val isVideo = mediaType == MediaType.VIDEO

        val form = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(10))
        }

        val titleInput = createInput(
            hint = "Media title",
            value = existing?.title.orEmpty()
        )

        val descriptionInput = createInput(
            hint = "Description or caption",
            value = existing?.description.orEmpty(),
            multiline = true
        )

        val mediaLinkInput = createInput(
            hint = if (isVideo) {
                "YouTube or Google Drive video link"
            } else {
                "Google Drive image link or direct image URL"
            },
            value = if (isVideo) {
                existing?.videoUrl.orEmpty()
            } else {
                existing?.imageUrl.orEmpty()
            }
        )

        val thumbnailInput = createInput(
            hint = "Optional thumbnail image URL",
            value = if (isVideo) existing?.imageUrl.orEmpty() else ""
        )

        form.addView(createFieldLabel("TITLE"))
        form.addView(titleInput)

        form.addView(createFieldLabel("DESCRIPTION / CAPTION"))
        form.addView(descriptionInput)

        form.addView(
            createFieldLabel(
                if (isVideo) "VIDEO LINK" else "PHOTO LINK"
            )
        )
        form.addView(mediaLinkInput)

        if (isVideo) {
            form.addView(createFieldLabel("VIDEO THUMBNAIL (OPTIONAL)"))
            form.addView(thumbnailInput)
        }

        val instructions = TextView(context).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#82756A"))
            setPadding(0, dp(10), 0, dp(10))

            text = if (isVideo) {
                "YouTube links automatically use a video thumbnail. " +
                        "Google Drive videos should be shared with Anyone with the link."
            } else {
                "For Google Drive photos, set General access to " +
                        "Anyone with the link and Viewer permission."
            }
        }

        form.addView(instructions)

        val activeCheckbox = CheckBox(context).apply {
            text = "Visible on customer website"
            textSize = 13f
            setTextColor(Color.parseColor("#68452F"))
            isChecked = existing?.active ?: true
        }

        form.addView(activeCheckbox)

        val scrollView = ScrollView(context).apply {
            addView(form)
            isFillViewport = false
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle(
                when {
                    existing != null -> "Edit gallery item"
                    isVideo -> "Add new video"
                    else -> "Add new photo"
                }
            )
            .setView(scrollView)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = titleInput.text.toString().trim()
                val description = descriptionInput.text.toString().trim()
                val mediaLink = mediaLinkInput.text.toString().trim()
                val thumbnailUrl = thumbnailInput.text.toString().trim()

                if (title.isBlank()) {
                    titleInput.error = "Enter a title."
                    return@setOnClickListener
                }

                if (!isHttpsUrl(mediaLink)) {
                    mediaLinkInput.error = "Enter a valid HTTPS link."
                    return@setOnClickListener
                }

                if (isVideo && !isSupportedVideoUrl(mediaLink)) {
                    mediaLinkInput.error =
                        "Use a YouTube or Google Drive video link."
                    return@setOnClickListener
                }

                if (isVideo && thumbnailUrl.isNotBlank() &&
                    !isHttpsUrl(thumbnailUrl)
                ) {
                    thumbnailInput.error = "Enter a valid HTTPS thumbnail link."
                    return@setOnClickListener
                }

                saveGalleryItem(
                    existing = existing,
                    mediaType = mediaType,
                    title = title,
                    description = description,
                    mediaLink = mediaLink,
                    thumbnailUrl = thumbnailUrl,
                    active = activeCheckbox.isChecked,
                    dialog = dialog
                )
            }
        }

        dialog.show()
    }

    private fun saveGalleryItem(
        existing: GalleryMedia?,
        mediaType: MediaType,
        title: String,
        description: String,
        mediaLink: String,
        thumbnailUrl: String,
        active: Boolean,
        dialog: AlertDialog
    ) {
        val isVideo = mediaType == MediaType.VIDEO

        val imageUrl = if (isVideo) thumbnailUrl else mediaLink
        val videoUrl = if (isVideo) mediaLink else ""

        val category = if (isVideo) "Video" else "Photo"

        val fields = hashMapOf<String, Any>(
            "title" to title,
            "category" to category,
            "imageUrl" to imageUrl,
            "videoUrl" to videoUrl,
            "description" to description,
            "active" to active,
            "updatedAt" to FieldValue.serverTimestamp()
        )

        progressGallery.visibility = View.VISIBLE

        val collection = db.collection("gallery")

        if (existing != null) {
            collection.document(existing.documentId)
                .set(fields, SetOptions.merge())
                .addOnSuccessListener {
                    if (!isAdded) return@addOnSuccessListener

                    progressGallery.visibility = View.GONE
                    dialog.dismiss()

                    Toast.makeText(
                        requireContext(),
                        "Gallery item updated successfully.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .addOnFailureListener { error ->
                    if (!isAdded) return@addOnFailureListener

                    progressGallery.visibility = View.GONE

                    Toast.makeText(
                        requireContext(),
                        "Update failed: ${error.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                }

            return
        }

        collection.get()
            .addOnSuccessListener { snapshot ->
                if (!isAdded) return@addOnSuccessListener

                val highestRow = snapshot.documents
                    .mapNotNull { it.getLong("rowNumber") }
                    .maxOrNull() ?: 1L

                // Keep row numbers compatible with the Apps Script adapter.
                val nextRow = maxOf(highestRow + 1L, snapshot.size().toLong() + 1L, 2L)

                val documentId = "r" + String.format(
                    Locale.US,
                    "%08d",
                    nextRow
                )

                fields["rowNumber"] = nextRow
                fields["createdAt"] = FieldValue.serverTimestamp()

                collection.document(documentId)
                    .set(fields)
                    .addOnSuccessListener {
                        if (!isAdded) return@addOnSuccessListener

                        progressGallery.visibility = View.GONE
                        dialog.dismiss()

                        Toast.makeText(
                            requireContext(),
                            "Gallery item added successfully.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .addOnFailureListener { error ->
                        if (!isAdded) return@addOnFailureListener

                        progressGallery.visibility = View.GONE

                        Toast.makeText(
                            requireContext(),
                            "Save failed: ${error.localizedMessage}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
            .addOnFailureListener { error ->
                if (!isAdded) return@addOnFailureListener

                progressGallery.visibility = View.GONE

                Toast.makeText(
                    requireContext(),
                    "Unable to prepare gallery item: ${error.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    // ---------------------------------------------------------
    // DELETE
    // ---------------------------------------------------------

    private fun confirmDelete(item: GalleryMedia) {
        AlertDialog.Builder(requireContext())
            .setTitle("Remove gallery item?")
            .setMessage(
                "Are you sure you want to remove \"${item.title}\"? " +
                        "This will also remove it from the customer website."
            )
            .setNegativeButton("Keep", null)
            .setPositiveButton("Remove") { _, _ ->
                deleteGalleryItem(item)
            }
            .show()
    }

    private fun deleteGalleryItem(item: GalleryMedia) {
        progressGallery.visibility = View.VISIBLE

        db.collection("gallery")
            .document(item.documentId)
            .delete()
            .addOnSuccessListener {
                if (!isAdded) return@addOnSuccessListener

                progressGallery.visibility = View.GONE

                Toast.makeText(
                    requireContext(),
                    "Gallery item removed.",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .addOnFailureListener { error ->
                if (!isAdded) return@addOnFailureListener

                progressGallery.visibility = View.GONE

                Toast.makeText(
                    requireContext(),
                    "Delete failed: ${error.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    // ---------------------------------------------------------
    // OPEN MEDIA
    // ---------------------------------------------------------

    private fun openMedia(item: GalleryMedia) {
        val link = if (item.isVideo) {
            item.videoUrl
        } else {
            item.imageUrl
        }

        if (link.isBlank()) {
            Toast.makeText(
                requireContext(),
                "No media link is available.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link))
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(
                requireContext(),
                "Unable to open this media link.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // ---------------------------------------------------------
    // URL HELPERS
    // ---------------------------------------------------------

    private fun isHttpsUrl(value: String): Boolean {
        return try {
            val uri = Uri.parse(value)
            uri.scheme.equals("https", ignoreCase = true) &&
                    !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    private fun isSupportedVideoUrl(value: String): Boolean {
        return try {
            val host = Uri.parse(value).host.orEmpty().lowercase(Locale.US)

            host == "youtu.be" ||
                    host.endsWith(".youtu.be") ||
                    host == "youtube.com" ||
                    host.endsWith(".youtube.com") ||
                    host == "drive.google.com" ||
                    host.endsWith(".drive.google.com")
        } catch (_: Exception) {
            false
        }
    }

    private fun getDriveFileId(value: String): String? {
        return try {
            val uri = Uri.parse(value)

            val queryId = uri.getQueryParameter("id")
            if (!queryId.isNullOrBlank()) return queryId

            val match = Regex("/d/([^/]+)").find(uri.path.orEmpty())
            match?.groupValues?.getOrNull(1)
        } catch (_: Exception) {
            null
        }
    }

    private fun getYoutubeVideoId(value: String): String? {
        return try {
            val uri = Uri.parse(value)
            val host = uri.host.orEmpty().lowercase(Locale.US)

            if (host == "youtu.be" || host.endsWith(".youtu.be")) {
                return uri.lastPathSegment
            }

            val queryId = uri.getQueryParameter("v")
            if (!queryId.isNullOrBlank()) return queryId

            val segments = uri.pathSegments

            val videoIndex = segments.indexOfFirst {
                it == "embed" || it == "shorts" || it == "live"
            }

            if (videoIndex >= 0 && videoIndex + 1 < segments.size) {
                segments[videoIndex + 1]
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getThumbnailUrl(item: GalleryMedia): String? {
        if (item.imageUrl.isNotBlank()) {
            val driveId = getDriveFileId(item.imageUrl)

            if (driveId != null) {
                return "https://drive.google.com/thumbnail?id=$driveId&sz=w900"
            }

            return item.imageUrl
        }

        if (item.isVideo) {
            val youtubeId = getYoutubeVideoId(item.videoUrl)

            if (!youtubeId.isNullOrBlank()) {
                return "https://img.youtube.com/vi/$youtubeId/hqdefault.jpg"
            }
        }

        return null
    }

    // ---------------------------------------------------------
    // DIALOG UI HELPERS
    // ---------------------------------------------------------

    private fun createInput(
        hint: String,
        value: String = "",
        multiline: Boolean = false
    ): EditText {
        val context = requireContext()

        return EditText(context).apply {
            this.hint = hint
            setText(value)

            textSize = 14f
            setTextColor(Color.parseColor("#2C211A"))
            setHintTextColor(Color.parseColor("#A18F80"))

            inputType = if (multiline) {
                InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                        InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            } else {
                InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_VARIATION_URI
            }

            isSingleLine = !multiline

            if (multiline) {
                minLines = 3
                maxLines = 4
                gravity = android.view.Gravity.TOP
            }

            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = createInputBackground()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                if (multiline) dp(95) else dp(48)
            ).apply {
                bottomMargin = dp(10)
            }
        }
    }

    private fun createFieldLabel(text: String): TextView {
        return TextView(requireContext()).apply {
            this.text = text
            textSize = 10f
            setTextColor(Color.parseColor("#68452F"))
            setTypeface(null, android.graphics.Typeface.BOLD)
            letterSpacing = 0.06f

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(9)
                bottomMargin = dp(6)
            }
        }
    }

    private fun createInputBackground(): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor("#F8F4EF"))
            cornerRadius = dp(10).toFloat()
            setStroke(dp(1), Color.parseColor("#E7DDD2"))
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    // ---------------------------------------------------------
    // RECYCLERVIEW ADAPTER
    // ---------------------------------------------------------

    private inner class GalleryAdapter(
        private val onEdit: (GalleryMedia) -> Unit,
        private val onDelete: (GalleryMedia) -> Unit,
        private val onOpen: (GalleryMedia) -> Unit
    ) : RecyclerView.Adapter<GalleryAdapter.GalleryViewHolder>() {

        private val items = mutableListOf<GalleryMedia>()

        private val mainHandler = Handler(Looper.getMainLooper())

        private val imageExecutor: ExecutorService =
            Executors.newFixedThreadPool(3)

        private val imageCache = ConcurrentHashMap<String, Bitmap>()

        inner class GalleryViewHolder(itemView: View) :
            RecyclerView.ViewHolder(itemView) {

            val thumbnail: ImageView =
                itemView.findViewById(R.id.ivGalleryThumbnail)

            val playIcon: TextView =
                itemView.findViewById(R.id.tvGalleryPlayIcon)

            val mediaType: TextView =
                itemView.findViewById(R.id.tvGalleryMediaType)

            val title: TextView =
                itemView.findViewById(R.id.tvGalleryTitle)

            val description: TextView =
                itemView.findViewById(R.id.tvGalleryDescription)

            val statusDot: View =
                itemView.findViewById(R.id.viewGalleryStatusDot)

            val status: TextView =
                itemView.findViewById(R.id.tvGalleryStatus)

            val openLink: TextView =
                itemView.findViewById(R.id.tvGalleryOpenLink)

            val editButton: Button =
                itemView.findViewById(R.id.btnEditGallery)

            val deleteButton: Button =
                itemView.findViewById(R.id.btnDeleteGallery)
        }

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): GalleryViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_gallery, parent, false)

            return GalleryViewHolder(view)
        }

        override fun onBindViewHolder(
            holder: GalleryViewHolder,
            position: Int
        ) {
            val item = items[position]

            holder.title.text = item.title

            holder.description.text = item.description.ifBlank {
                "No description provided."
            }

            holder.mediaType.text = if (item.isVideo) {
                "VIDEO"
            } else {
                "PHOTO"
            }

            holder.playIcon.visibility =
                if (item.isVideo) View.VISIBLE else View.GONE

            holder.status.text = if (item.active) {
                "Visible on website"
            } else {
                "Hidden from website"
            }

            holder.status.setTextColor(
                if (item.active) {
                    Color.parseColor("#2F7757")
                } else {
                    Color.parseColor("#A84338")
                }
            )

            holder.statusDot.backgroundTintList =
                ColorStateList.valueOf(
                    if (item.active) {
                        Color.parseColor("#2F7757")
                    } else {
                        Color.parseColor("#A84338")
                    }
                )

            holder.openLink.visibility =
                if (item.imageUrl.isNotBlank() || item.videoUrl.isNotBlank()) {
                    View.VISIBLE
                } else {
                    View.GONE
                }

            holder.openLink.setOnClickListener {
                onOpen(item)
            }

            holder.itemView.setOnClickListener {
                onOpen(item)
            }

            holder.editButton.setOnClickListener {
                onEdit(item)
            }

            holder.deleteButton.setOnClickListener {
                onDelete(item)
            }

            val thumbnailUrl = getThumbnailUrl(item)

            holder.thumbnail.setImageResource(
                android.R.drawable.ic_menu_gallery
            )

            holder.thumbnail.tag = thumbnailUrl

            if (!thumbnailUrl.isNullOrBlank()) {
                loadThumbnail(holder.thumbnail, thumbnailUrl)
            }
        }

        override fun getItemCount(): Int = items.size

        fun submitList(newItems: List<GalleryMedia>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        private fun loadThumbnail(
            imageView: ImageView,
            imageUrl: String
        ) {
            val cachedBitmap = imageCache[imageUrl]

            if (cachedBitmap != null) {
                imageView.setImageBitmap(cachedBitmap)
                return
            }

            imageExecutor.execute {
                val bitmap = downloadBitmap(imageUrl)

                if (bitmap != null) {
                    imageCache[imageUrl] = bitmap

                    mainHandler.post {
                        if (imageView.tag == imageUrl) {
                            imageView.setImageBitmap(bitmap)
                        }
                    }
                }
            }
        }

        private fun downloadBitmap(imageUrl: String): Bitmap? {
            var connection: HttpURLConnection? = null

            return try {
                connection = URL(imageUrl)
                    .openConnection() as HttpURLConnection

                connection.connectTimeout = 12000
                connection.readTimeout = 15000
                connection.instanceFollowRedirects = true
                connection.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 Android ZayugCuts"
                )

                val responseCode = connection.responseCode

                if (responseCode !in 200..299) {
                    return null
                }

                connection.inputStream.use { input ->
                    BitmapFactory.decodeStream(input)
                }
            } catch (_: Exception) {
                null
            } finally {
                connection?.disconnect()
            }
        }

        fun release() {
            imageExecutor.shutdownNow()
            imageCache.clear()
        }
    }

    override fun onDestroyView() {
        galleryListener?.remove()
        galleryListener = null

        if (::galleryAdapter.isInitialized) {
            rvGallery.adapter = null
            galleryAdapter.release()
        }

        super.onDestroyView()
    }
}
