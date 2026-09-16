package com.hades.safepath.ui.hardware

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.hades.safepath.databinding.FragmentNodeDashboardBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class NodeDashboardFragment : Fragment() {

    private var _binding: FragmentNodeDashboardBinding? = null
    private val binding get() = _binding!!

    private val viewModel: NodeDashboardViewModel by viewModels()
    private lateinit var adapter: NodeAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNodeDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = NodeAdapter()
        binding.rvNodes.layoutManager = LinearLayoutManager(requireContext())
        binding.rvNodes.adapter = adapter

        binding.btnStartSim.setOnClickListener {
            viewModel.startSimulator()
        }

        binding.btnStopSim.setOnClickListener {
            viewModel.stopSimulator()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.nodes.collect { nodes ->
                    adapter.submitList(nodes)
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
