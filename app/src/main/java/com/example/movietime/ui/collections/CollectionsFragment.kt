package com.example.movietime.ui.collections

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.movietime.R
import com.example.movietime.databinding.FragmentCollectionsBinding
import androidx.navigation.fragment.findNavController
import com.example.movietime.ui.universe.UniversesActivity
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class CollectionsFragment : Fragment() {

    private var _binding: FragmentCollectionsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: CollectionsViewModel by viewModels()
    private lateinit var adapter: CollectionsAdapter
    private lateinit var smartAdapter: SmartCollectionAdapter
    private var lastNavTime = 0L

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCollectionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        setupRecyclerView()
        setupEmptyState()
        setupSmartRecyclerView()
        setupObservers()
        setupClickListeners()
    }

    private fun setupEmptyState() {
        binding.tvEmptyState.apply {
            layoutEmptyIcon.isVisible = false
            tvEmptyTitle.text = getString(com.example.movietime.R.string.no_collections)
            tvEmptyMessage.isVisible = false
            btnEmptyAction.isVisible = false
        }
    }

    private fun setupRecyclerView() {
        adapter = CollectionsAdapter(
            onCollectionClick = { collection ->
                // Debounce: rapid double-tap would push two detail screens
                val now = System.currentTimeMillis()
                if (now - lastNavTime > 500L) {
                    lastNavTime = now
                    val bundle = Bundle().apply {
                        putLong("collection_id", collection.collection.id)
                    }
                    findNavController().navigate(R.id.action_collections_to_detail, bundle)
                }
            }
        )
        
        binding.rvCollections.apply {
            // item_collection is a horizontal row layout (cover left, texts
            // right); a 2-column grid squeezed it so names were clipped off.
            layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.VERTICAL, false)
            adapter = this@CollectionsFragment.adapter
        }
    }

    private fun setupSmartRecyclerView() {
        smartAdapter = SmartCollectionAdapter { collection ->
            SmartCollectionDetailsActivity.start(requireContext(), collection.id)
        }
        binding.rvSmart.apply {
            layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
            adapter = smartAdapter
        }
    }

    private fun setupObservers() {
        viewModel.collections.observe(viewLifecycleOwner) { collections ->
            adapter.submitList(collections)
            binding.tvEmptyState.root.isVisible = collections.isEmpty()
            binding.rvCollections.isVisible = collections.isNotEmpty()
        }

        viewModel.smart.observe(viewLifecycleOwner) { smart ->
            binding.layoutSmart.isVisible = !smart.isNullOrEmpty()
            if (!smart.isNullOrEmpty()) {
                smartAdapter.submitList(smart)
            }
        }
    }

    private fun setupClickListeners() {
        binding.toolbar.setNavigationOnClickListener {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }
        
        binding.fabCreateCollection.setOnClickListener {
            showCreateCollectionDialog()
        }

        binding.chipUniverses.setOnClickListener {
            UniversesActivity.start(requireContext())
        }
    }

    private fun showCreateCollectionDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_create_collection, null)
        val etName = dialogView.findViewById<EditText>(R.id.etCollectionName)
        val etDescription = dialogView.findViewById<EditText>(R.id.etCollectionDescription)

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.new_collection)
            .setView(dialogView)
            .setPositiveButton(R.string.create_collection) { _, _ ->
                val name = etName.text.toString().trim()
                val description = etDescription.text.toString().trim()
                
                if (name.isNotEmpty()) {
                    viewModel.createCollection(name, description)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
