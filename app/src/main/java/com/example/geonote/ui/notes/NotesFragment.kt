package com.example.geonote.ui.notes

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.FragmentNavigatorExtras
import androidx.navigation.fragment.findNavController
import androidx.core.view.doOnPreDraw
import com.example.geonote.ui.common.Motion
import com.google.android.material.transition.Hold
import java.util.concurrent.TimeUnit
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.geonote.R
import com.example.geonote.databinding.FragmentNotesBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class NotesFragment : Fragment() {

    private val viewModel: NoteViewModel by viewModels()
    private val notesAdapter by lazy {
        NotesAdapter(
            onNoteClick = { selectedNote, card ->
                // Tıklanan notun ID'sini (String UUID) detay ekranına gönderiyoruz
                val action = NotesFragmentDirections.notesToNoteDetail(noteId = selectedNote.id)
                if (findNavController().currentDestination?.id == R.id.notesFragment) {
                    findNavController().navigate(
                        action,
                        FragmentNavigatorExtras(card to "note_card_${selectedNote.id}")
                    )
                }
            }
        )
    }

    private var _binding: FragmentNotesBinding? = null
    private val binding get() = _binding!!

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Detay açılırken liste yerinde kalsın; kart/FAB detaya genişler
        exitTransition = Hold().apply { duration = 400L }
        reenterTransition = Hold().apply { duration = 400L }
    }

    // Geçiş ve başlık animasyonu, liste ilk kez çizilince (ya da zaman aşımında) bir kez başlar
    private var enterStarted = false

    private fun startEnter() {
        if (enterStarted) return
        val b = _binding ?: return
        enterStarted = true
        startPostponedEnterTransition()
        Motion.fadeInUp(b.txtNotesTitle)
        Motion.fadeInUp(b.txtNotesSubtitle, delayMs = 80L)
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_notes, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentNotesBinding.bind(view)
        enterStarted = false
        // Kartlar çizilmeden geri dönüş geçişi başlamasın (en çok 400 ms beklenir)
        postponeEnterTransition(400L, TimeUnit.MILLISECONDS)
        binding.txtNotesTitle.alpha = 0f
        binding.txtNotesSubtitle.alpha = 0f
        view.postDelayed({ startEnter() }, 420L)

        binding.notesFragmentRec.apply {
            // Notlar + en altta anı defteri görseli
            adapter = ConcatAdapter(notesAdapter, footerAdapter)
            layoutManager = LinearLayoutManager(requireContext())
            // Ekran boyutu değişince (döndürme, klavye) görseli yeniden boyutlandır
            addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
                if (bottom - top != oldBottom - oldTop) updateIllustration()
            }
        }

        // Liste açıldığında senkronize olmamış notları buluta göndermeyi dene
        viewModel.syncNotes()

        // Yeni not ekleme: noteId varsayılan "-1" olduğu için detay ekranı boş açılır
        binding.fabAddNote.setOnClickListener {
            val action = NotesFragmentDirections.notesToNoteDetail()
            if (findNavController().currentDestination?.id == R.id.notesFragment) {
                findNavController().navigate(
                    action,
                    FragmentNavigatorExtras(binding.fabAddNote to "fab_new_note")
                )
            }
        }

        // Tekrar dene: günlük listesini yeniden okur
        binding.btnNotesRetry.setOnClickListener { viewModel.retryNotes() }

        // Haritada göster: sayfa içi başlıktaki düğme
        binding.btnShowMap.setOnClickListener {
            val action = NotesFragmentDirections.notesToMap()
            if (findNavController().currentDestination?.id == R.id.notesFragment) {
                findNavController().navigate(action)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.noteStateVisible.collect { state ->
                when (state) {
                    is NoteState.Loading -> {
                        // Yükleniyor durumu
                        binding.progressBar.isVisible = true
                        binding.blockNotesError.isVisible = false
                    }
                    is NoteState.Success -> {
                        binding.progressBar.isVisible = false
                        // Boş durum mesajını anı defteri görseli veriyor
                        binding.blockNotesError.isVisible = false
                        binding.notesFragmentRec.isVisible = true
                        notesEmpty = state.noteList.isEmpty()
                        // Liste çizildikten sonra kalan boşluğa göre görseli boyutlandır
                        // Liste en üstteyken başa anı gelirse yine en üstte kal: RecyclerView yoksa eski ilk öğeye
                        // (açılışta alttaki defter görseline) tutunur ve yeni anılar yukarıda gizli kalır
                        val list = binding.notesFragmentRec
                        val stayOnTop = !list.canScrollVertically(-1) &&
                            notesAdapter.currentList.firstOrNull()?.id != state.noteList.firstOrNull()?.id
                        notesAdapter.submitList(state.noteList) {
                            if (stayOnTop) _binding?.notesFragmentRec?.scrollToPosition(0)
                            updateIllustration()
                            // Liste arka planda hesaplanır: ekran bu arada kapanmış olabilir
                            _binding?.notesFragmentRec?.doOnPreDraw { startEnter() }
                        }
                    }
                    is NoteState.Error -> {
                        // Hata durumu: boş görsel yerine gerçek hata mesajı ve "Tekrar dene"
                        binding.progressBar.isVisible = false
                        binding.notesFragmentRec.isVisible = false
                        startEnter()
                        binding.txtNotesError.text = "Anıların yüklenemedi. ${state.message}"
                        binding.blockNotesError.isVisible = true
                    }
                }
            }
        }
    }

    private var notesEmpty = true
    private val footerAdapter = JournalFooterAdapter()

    // Anı defteri görseli listenin son öğesi: kartların altında kalan boşluk kadar yer kaplar.
    // Anı eklendikçe küçülür ama en küçük boyutta kalır, kaybolmaz.
    private fun updateIllustration() {
        val b = _binding ?: return
        b.notesFragmentRec.post {
            val binding = _binding ?: return@post
            val list = binding.notesFragmentRec
            val density = resources.displayMetrics.density
            // Kartların kapladığı yükseklik = tüm içerik - şu anki görsel yüksekliği
            val cards = (list.computeVerticalScrollRange() - footerAdapter.height).coerceAtLeast(0)
            val free = list.height - list.paddingTop - list.paddingBottom - cards
            val height = illustrationHeight(
                freeSpace = free,
                minHeight = (170 * density).toInt(),
                maxHeight = (440 * density).toInt()
            )
            footerAdapter.update(
                newHeight = height,
                notesEmpty = notesEmpty,
                subtitleVisible = height > (230 * density).toInt()
            )
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}