package com.hades.safepath.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.children
import androidx.fragment.app.viewModels
import androidx.fragment.app.activityViewModels
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import com.hades.safepath.R
import com.hades.safepath.databinding.BottomSheetReportAlertBinding
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class ReportAlertBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetReportAlertBinding? = null
    private val binding get() = _binding!!
    private val viewModel: AlertViewModel by viewModels()
    private val mapViewModel: MapViewModel by activityViewModels()

    private var userLatitude: Double = 0.0
    private var userLongitude: Double = 0.0
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?,
                               savedInstanceState: Bundle?): View {
        _binding = BottomSheetReportAlertBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        // Get current location immediately
        getCurrentLocation()

        // Disaster type chips
        val types = listOf("🌊 Flood", "🏔 Landslide", "🔥 Fire",
                           "🌪 Tsunami", "⚡ Earthquake", "🚨 Other")
        types.forEach { type ->
            val chip = Chip(requireContext()).apply {
                text = type
                isCheckable = true
                chipBackgroundColor = ColorStateList.valueOf(Color.parseColor("#2C2C2C"))
                setTextColor(Color.parseColor("#FFFFFF"))
                chipStrokeColor = ColorStateList.valueOf(Color.parseColor("#4D4D4D"))
                chipStrokeWidth = 1f
                isCheckedIconVisible = false
                setOnCheckedChangeListener { _, checked ->
                    if (checked) {
                        chipBackgroundColor = ColorStateList.valueOf(Color.parseColor("#D72B2B"))
                    } else {
                        chipBackgroundColor = ColorStateList.valueOf(Color.parseColor("#2C2C2C"))
                    }
                }
            }
            binding.chipGroupType.addView(chip)
        }

        var selectedSeverity = "MODERATE"
        val severityButtons = mapOf(
            binding.btnSevLow      to "LOW",
            binding.btnSevModerate to "MODERATE",
            binding.btnSevHigh     to "HIGH",
            binding.btnSevCritical to "CRITICAL"
        )
        val severityColors = mapOf(
            "LOW"      to "#22C55E",
            "MODERATE" to "#F0A500",
            "HIGH"     to "#EF4444",
            "CRITICAL" to "#D72B2B"
        )

        fun selectSeverityButton(btn: com.google.android.material.button.MaterialButton, colorHex: String) {
            btn.backgroundTintList = ColorStateList.valueOf(
                Color.parseColor(colorHex).let {
                    Color.argb(50, Color.red(it), Color.green(it), Color.blue(it))
                }
            )
            btn.setTextColor(Color.parseColor(colorHex))
        }

        // Default: Moderate selected
        selectSeverityButton(binding.btnSevModerate, "#F0A500")

        severityButtons.forEach { (btn, sev) ->
            btn.setOnClickListener {
                severityButtons.keys.forEach { b ->
                    b.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#2C2C2C"))
                    b.setTextColor(Color.parseColor(severityColors[severityButtons[b]!!]!!))
                }
                selectSeverityButton(btn, severityColors[sev]!!)
                selectedSeverity = sev
            }
        }

        // Submit button
        binding.btnSubmitAlert.setOnClickListener {
            val selectedChip = binding.chipGroupType.children
                .filterIsInstance<Chip>()
                .firstOrNull { it.isChecked }

            if (selectedChip == null) {
                Toast.makeText(context, "Please select a disaster type", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (userLatitude == 0.0) {
                Toast.makeText(context, "Getting your location...", Toast.LENGTH_SHORT).show()
                getCurrentLocation()
                return@setOnClickListener
            }

            val type = selectedChip.text.toString()
                .replace("🌊 ", "").replace("🏔 ", "").replace("🔥 ", "")
                .replace("🌪 ", "").replace("⚡ ", "").replace("🚨 ", "")

            val description = binding.etDescription.text.toString().trim()
            val district = binding.spinnerDistrict.selectedItem.toString()

            binding.btnSubmitAlert.isEnabled = false
            binding.btnSubmitAlert.text = "Submitting..."

            viewModel.reportAlert(type, selectedSeverity, description,
                userLatitude, userLongitude, district)
        }

        // Observe submission result
        viewModel.reportResult.observe(viewLifecycleOwner) { result ->
            result.onSuccess {
                val selectedChip = binding.chipGroupType.children
                    .filterIsInstance<Chip>()
                    .firstOrNull { it.isChecked }
                val type = selectedChip?.text?.toString()
                    ?.replace("🌊 ", "")?.replace("🏔 ", "")?.replace("🔥 ", "")
                    ?.replace("🌪 ", "")?.replace("⚡ ", "")?.replace("🚨 ", "") ?: "general"
                
                val prefs = requireContext().getSharedPreferences("safepath_prefs", android.content.Context.MODE_PRIVATE)
                prefs.edit().putString("last_alert_type", type.lowercase()).apply()

                mapViewModel.loadActiveAlerts()

                Toast.makeText(context, "✅ Alert submitted. Stay safe.",
                    Toast.LENGTH_LONG).show()
                dismiss()
            }.onFailure { e ->
                binding.btnSubmitAlert.isEnabled = true
                binding.btnSubmitAlert.text = "Submit Alert"
                Toast.makeText(context, "Failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun getCurrentLocation() {
        if (ContextCompat.checkSelfPermission(requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 100)
            return
        }

        binding.tvLocationStatus.text = "📍 Getting your location..."
        binding.tvLocationStatus.setTextColor(Color.parseColor("#F0A500"))

        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { location ->
                if (location != null) {
                    userLatitude = location.latitude
                    userLongitude = location.longitude
                    binding.tvLocationStatus.text =
                        "📍 Location captured (${String.format("%.4f", location.latitude)}, " +
                        "${String.format("%.4f", location.longitude)})"
                    binding.tvLocationStatus.setTextColor(Color.parseColor("#22C55E"))
                } else {
                    binding.tvLocationStatus.text = "⚠️ Could not get location. Try again."
                    binding.tvLocationStatus.setTextColor(Color.parseColor("#D72B2B"))
                }
            }
            .addOnFailureListener { e ->
                binding.tvLocationStatus.text = "⚠️ Location error: ${e.message}"
                binding.tvLocationStatus.setTextColor(Color.parseColor("#D72B2B"))
            }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
