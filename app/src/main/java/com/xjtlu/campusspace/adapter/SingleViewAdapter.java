package com.xjtlu.campusspace.adapter;

import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/** Supplies a single, already inflated header to a composed list. */
public final class SingleViewAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private final View view;

    public SingleViewAdapter(View view) {
        this.view = view;
    }

    @NonNull
    @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new RecyclerView.ViewHolder(view) { };
    }

    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) { }

    @Override public int getItemCount() {
        return 1;
    }
}
