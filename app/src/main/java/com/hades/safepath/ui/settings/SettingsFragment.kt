package com.hades.safepath.ui.settings

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.hades.safepath.R
import com.hades.safepath.data.remote.SupabaseClient
import com.hades.safepath.databinding.FragmentSettingsBinding
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// No @AndroidEntryPoint needed — no Hilt injections in this fragment
class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toolbar.setNavigationOnClickListener {
            findNavController().navigateUp()
        }

        val prefs = requireActivity()
            .getSharedPreferences("safepath_prefs", Context.MODE_PRIVATE)

        // Dark mode switch
        val isDark = prefs.getBoolean("dark_mode", true)
        binding.switchDarkMode.isChecked = isDark
        binding.tvModeLabel.text = if (isDark) "Dark Mode" else "Light Mode"
        binding.switchDarkMode.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("dark_mode", checked).apply()
            binding.tvModeLabel.text = if (checked) "Dark Mode" else "Light Mode"
            AppCompatDelegate.setDefaultNightMode(
                if (checked) AppCompatDelegate.MODE_NIGHT_YES
                else AppCompatDelegate.MODE_NIGHT_NO
            )
        }

        // Notifications switch
        val notifEnabled = prefs.getBoolean("notifications_enabled", true)
        binding.switchNotifications.isChecked = notifEnabled
        binding.switchNotifications.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("notifications_enabled", checked).apply()
        }

        // Log out
        binding.btnLogout.setOnClickListener {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    SupabaseClient.client.auth.signOut()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                withContext(Dispatchers.Main) {
                    if (isAdded) {
                        findNavController().navigate(R.id.action_global_authFragment)
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
