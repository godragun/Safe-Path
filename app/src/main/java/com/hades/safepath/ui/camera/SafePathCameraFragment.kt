package com.hades.safepath.ui.camera

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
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
import com.hades.safepath.R
import com.hades.safepath.camera.CameraSessionUi
import com.hades.safepath.camera.SafePathCameraNode
import com.hades.safepath.databinding.FragmentSafepathCameraBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@AndroidEntryPoint
class SafePathCameraFragment : Fragment() {

    private var _binding: FragmentSafepathCameraBinding? = null
    private val binding get() = _binding!!
    private val viewModel: SafePathCameraViewModel by viewModels()

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSafepathCameraBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        val node = nodeFromArgs()
        viewModel.ensureNode(node)
        viewModel.connect()

        binding.btnRetryConnect.setOnClickListener { viewModel.connect() }
        binding.btnOpenWifi.setOnClickListener { viewModel.openWifiSettings() }
        binding.btnCapture.setOnClickListener { viewModel.capture() }
        binding.btnRefreshStatus.setOnClickListener { viewModel.refreshStatus() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.session.collect { ui -> bindSession(ui) }
            }
        }
    }

    private fun bindSession(ui: CameraSessionUi) {
        val node = ui.node
        binding.tvNodeId.text = node?.nodeId ?: "—"
        binding.tvConnectionLabel.text = when {
            ui.connected && ui.status?.isOnline == true ->
                getString(R.string.camera_status_connected_online)
            ui.connected -> getString(R.string.camera_status_connected)
            else -> getString(R.string.camera_status_disconnected)
        }

        val dot = binding.viewStatusDot.background as? GradientDrawable
            ?: GradientDrawable().also {
                it.shape = GradientDrawable.OVAL
                binding.viewStatusDot.background = it
            }
        dot.setColor(
            if (ui.connected) Color.parseColor("#22C55E") else Color.parseColor("#EF4444")
        )

        val hint = ui.wifiHint
        binding.tvWifiHint.isVisible = !hint.isNullOrBlank()
        binding.tvWifiHint.text = hint
        binding.btnOpenWifi.isVisible = !hint.isNullOrBlank() && !ui.connected

        binding.progress.isVisible = ui.busy
        binding.btnCapture.isEnabled = !ui.busy
        binding.btnRefreshStatus.isEnabled = !ui.busy
        binding.btnRetryConnect.isEnabled = !ui.busy

        ui.bitmap?.let { binding.imgCapture.setImageBitmap(it) }

        binding.tvLastUpdated.text = ui.lastUpdatedMs?.let {
            getString(R.string.last_updated_at, timeFormat.format(Date(it)))
        } ?: getString(R.string.last_updated_none)

        binding.tvMetaNode.text = getString(
            R.string.camera_meta_node,
            node?.nodeId ?: "—",
            node?.deviceName ?: "—"
        )
        binding.tvMetaLocation.text = if (node?.hasLocation == true) {
            getString(R.string.camera_meta_location, node.latitude, node.longitude)
        } else {
            getString(R.string.location_unavailable)
        }

        binding.tvMessage.text = ui.message.orEmpty()
        binding.tvMessage.isVisible = !ui.message.isNullOrBlank()
    }

    private fun nodeFromArgs(): SafePathCameraNode {
        val args = requireArguments()
        val name = args.getString("deviceName").orEmpty().ifBlank { "SafePath-CAM-001" }
        return SafePathCameraNode(
            nodeId = args.getString("nodeId").orEmpty().ifBlank { "SP-CAM-001" },
            deviceName = name,
            bluetoothAddress = args.getString("bluetoothAddress").orEmpty(),
            wifiSsid = args.getString("wifiSsid").orEmpty().ifBlank { name },
            wifiPassword = args.getString("wifiPassword")
                ?: SafePathCameraNode.DEFAULT_WIFI_PASSWORD,
            wifiIp = args.getString("wifiIp") ?: SafePathCameraNode.DEFAULT_WIFI_IP,
            rssi = args.getInt("rssi", -70)
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
