package com.example.geonote.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.example.geonote.R
import com.example.geonote.databinding.FragmentAuthBinding
import com.example.geonote.ui.common.linkLegalPages
import com.google.android.material.tabs.TabLayout
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class AuthFragment : Fragment() {

    private val viewModel: AuthViewModel by viewModels()

    private var _binding: FragmentAuthBinding? = null
    private val binding get() = _binding!!

    // Profil tamamlama adımında sadece ad alanı ve "Devam" görünür
    private var needsProfile = false

    private val isRegisterTab get() = binding.tabAuth.selectedTabPosition == 1

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_auth, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentAuthBinding.bind(view)

        binding.tabAuth.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) = renderForm()
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })

        binding.btnSubmit.setOnClickListener {
            val name = binding.inputDisplayName.text.toString()
            val email = binding.inputEmail.text.toString()
            val password = binding.inputPassword.text.toString()
            when {
                needsProfile -> viewModel.completeProfile(name)
                isRegisterTab -> viewModel.register(name, email, password)
                else -> viewModel.login(email, password)
            }
        }
        binding.txtForgotPassword.setOnClickListener {
            viewModel.resetPassword(binding.inputEmail.text.toString())
        }

        binding.txtPrivacy.linkLegalPages()

        renderForm()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }

        // Zaten giriş yapılmışsa profili kontrol edip doğrudan notlara geçer
        viewModel.checkSession()
    }

    private fun render(state: AuthState) {
        binding.progressAuth.isVisible = state is AuthState.Loading
        binding.btnSubmit.isEnabled = state !is AuthState.Loading
        when (state) {
            is AuthState.LoggedIn -> {
                // Çift navigasyonu önle: hâlâ auth ekranındaysak geç
                val nav = findNavController()
                if (nav.currentDestination?.id == R.id.authFragment) {
                    nav.navigate(AuthFragmentDirections.authToNotes())
                }
            }
            is AuthState.NeedsProfile -> {
                needsProfile = true
                renderForm()
                showStatus("Profilini tamamlamak için görünen adını gir.", false)
            }
            is AuthState.Message -> showStatus(state.text, false)
            is AuthState.Error -> showStatus(state.message, true)
            else -> binding.txtStatus.isVisible = false
        }
    }

    private fun showStatus(text: String, isError: Boolean) {
        binding.txtStatus.text = text
        binding.txtStatus.setTextColor(
            requireContext().getColor(if (isError) R.color.kirmizi else R.color.soluk)
        )
        binding.txtStatus.isVisible = true
    }

    // Sekmeye ve profil adımına göre alanları gösterir/gizler
    private fun renderForm() {
        binding.tabAuth.isVisible = !needsProfile
        binding.layoutDisplayName.isVisible = needsProfile || isRegisterTab
        binding.layoutEmail.isVisible = !needsProfile
        binding.layoutPassword.isVisible = !needsProfile
        binding.txtForgotPassword.isVisible = !needsProfile && !isRegisterTab
        binding.txtPrivacy.isVisible = !needsProfile && isRegisterTab
        binding.btnSubmit.text = when {
            needsProfile -> "Devam"
            isRegisterTab -> "Kayıt ol"
            else -> "Giriş yap"
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
