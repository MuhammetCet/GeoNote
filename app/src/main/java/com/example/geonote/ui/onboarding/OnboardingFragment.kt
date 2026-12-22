package com.example.geonote.ui.onboarding

import android.animation.ValueAnimator
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isInvisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.viewpager2.widget.ViewPager2
import com.example.geonote.R
import com.example.geonote.databinding.FragmentOnboardingBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlin.math.abs

// İlk açılış tanıtımı: 3 kaydırılabilir sayfa. Bitince kendini yığından çıkarıp giriş ekranına geçer.
@AndroidEntryPoint
class OnboardingFragment : Fragment(R.layout.fragment_onboarding) {

    private val viewModel: OnboardingViewModel by viewModels()

    private var _binding: FragmentOnboardingBinding? = null
    private val binding get() = _binding!!
    private var pageCallback: ViewPager2.OnPageChangeCallback? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentOnboardingBinding.bind(view)
        val pager = binding.pager
        pager.adapter = OnboardingPagesAdapter()
        addDots()

        // Hafif hareket: kaydırırken çizim metinden biraz geride kalır ve solar
        if (ValueAnimator.areAnimatorsEnabled()) {
            pager.setPageTransformer { page, position ->
                page.findViewById<View>(R.id.imgArt)?.let { art ->
                    art.translationX = -position * art.width * 0.25f
                    art.alpha = 1f - abs(position).coerceAtMost(1f) * 0.6f
                }
            }
        }

        // Geri tuşu önceki sayfaya döner; ilk sayfada uygulamadan çıkılır
        val back = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (pager.currentItem > 0) goTo(pager.currentItem - 1) else requireActivity().finish()
            }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, back)

        pageCallback = object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = renderPage(position)
        }.also { pager.registerOnPageChangeCallback(it) }
        renderPage(pager.currentItem)

        binding.btnSkip.setOnClickListener { finishIntro() }
        binding.btnNext.setOnClickListener {
            if (viewModel.isLastPage(pager.currentItem)) finishIntro() else goTo(pager.currentItem + 1)
        }
    }

    private fun goTo(position: Int) =
        binding.pager.setCurrentItem(position, ValueAnimator.areAnimatorsEnabled())

    private fun addDots() {
        val density = resources.displayMetrics.density
        repeat(viewModel.pageCount) {
            val dot = View(requireContext()).apply { setBackgroundResource(R.drawable.bg_intro_dot) }
            val size = (8 * density).toInt()
            binding.dots.addView(dot, LinearLayout.LayoutParams(size, size).apply {
                marginStart = size / 2
                marginEnd = size / 2
            })
        }
    }

    private fun renderPage(position: Int) {
        val density = resources.displayMetrics.density
        for (i in 0 until binding.dots.childCount) {
            val dot = binding.dots.getChildAt(i)
            val selected = i == position
            dot.isSelected = selected
            dot.layoutParams = dot.layoutParams.apply { width = ((if (selected) 24 else 8) * density).toInt() }
        }
        binding.dots.contentDescription = getString(R.string.intro_page_of, position + 1, viewModel.pageCount)
        val last = viewModel.isLastPage(position)
        binding.btnNext.setText(if (last) R.string.intro_start else R.string.intro_next)
        binding.btnSkip.isInvisible = last
    }

    private fun finishIntro() {
        val nav = findNavController()
        if (nav.currentDestination?.id != R.id.onboardingFragment) return // çift dokunuş
        viewModel.finish()
        nav.navigate(R.id.onboardingToAuth)
    }

    override fun onDestroyView() {
        pageCallback?.let { binding.pager.unregisterOnPageChangeCallback(it) }
        pageCallback = null
        super.onDestroyView()
        _binding = null
    }
}
