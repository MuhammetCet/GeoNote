package com.example.geonote.ui.onboarding

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.recyclerview.widget.RecyclerView
import com.example.geonote.R
import com.example.geonote.databinding.ItemOnboardingPageBinding

class OnboardingPagesAdapter : RecyclerView.Adapter<OnboardingPagesAdapter.Holder>() {

    class Page(@DrawableRes val art: Int, @StringRes val title: Int, @StringRes val body: Int)

    val pages = listOf(
        Page(R.drawable.ill_travel_journal, R.string.intro_write_title, R.string.intro_write_body),
        Page(R.drawable.ill_intro_map, R.string.intro_map_title, R.string.intro_map_body),
        Page(R.drawable.ill_intro_share, R.string.intro_share_title, R.string.intro_share_body)
    )

    class Holder(val binding: ItemOnboardingPageBinding) : RecyclerView.ViewHolder(binding.root)

    override fun getItemCount() = pages.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemOnboardingPageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val page = pages[position]
        holder.binding.imgArt.setImageResource(page.art)
        holder.binding.txtTitle.setText(page.title)
        holder.binding.txtBody.setText(page.body)
    }
}
