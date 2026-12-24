package com.jsoft.diffusionpaint.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jsoft.diffusionpaint.MainActivity;
import com.jsoft.diffusionpaint.R;
import com.jsoft.diffusionpaint.dto.Sketch;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

public class SketchGridAdapter extends RecyclerView.Adapter<SketchGridAdapter.ViewHolder> {

    private final MainActivity activity;
    private final List<Sketch> sketches;
    private static final SimpleDateFormat PROMPT_DATE_FORMAT =
            new SimpleDateFormat("dd MMM yyyy", Locale.getDefault());

    public SketchGridAdapter(MainActivity activity, List<Sketch> sketches) {
        this.activity = activity;
        this.sketches = sketches;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_sketch_card, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Sketch currentSketch = sketches.get(position);
        holder.imageView.setImageBitmap(currentSketch.getImgPreview());

        String dateText = currentSketch.getCreateDate() != null
                ? PROMPT_DATE_FORMAT.format(currentSketch.getCreateDate())
                : "";
        holder.dateView.setText(dateText);

        String prompt = currentSketch.getPrompt() != null ? currentSketch.getPrompt().trim() : "";
        boolean isGroup = currentSketch.getChildren() != null && currentSketch.getChildren().size() > 1;

        if (isGroup) {
            holder.projectBadge.setVisibility(View.VISIBLE);
            holder.projectCount.setText(String.valueOf(currentSketch.getChildren().size()));
            holder.titleView.setText(prompt.isEmpty() ? "Project #" + currentSketch.getId() : prompt);
            holder.card.setOnClickListener(view -> activity.showGrid(currentSketch.getId()));
        } else {
            holder.projectBadge.setVisibility(View.GONE);
            holder.titleView.setText(prompt.isEmpty() ? "Untitled sketch" : prompt);
            holder.card.setOnClickListener(view -> activity.gotoDrawingActivity(currentSketch.getId()));
        }

        holder.card.setOnLongClickListener(v -> showDeleteDialog(currentSketch, isGroup));
    }

    @Override
    public int getItemCount() {
        return sketches.size();
    }

    private boolean showDeleteDialog(Sketch sketch, boolean isGroup) {
        String title = isGroup ? "Delete project?" : "Delete sketch?";
        String message = isGroup
                ? "This removes all " + sketch.getChildren().size() + " images in this project."
                : "This action cannot be undone.";
        new MaterialAlertDialogBuilder(activity)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Delete", (dialog, id) -> activity.deleteSketch(sketch))
                .setNegativeButton(R.string.cancel, (dialog, id) -> dialog.dismiss())
                .show();
        return true;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final ImageView imageView;
        final TextView titleView;
        final TextView dateView;
        final LinearLayout projectBadge;
        final TextView projectCount;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.card_sketch);
            imageView = itemView.findViewById(R.id.sketch_preview);
            titleView = itemView.findViewById(R.id.sketch_description);
            dateView = itemView.findViewById(R.id.sketch_date);
            projectBadge = itemView.findViewById(R.id.project_badge);
            projectCount = itemView.findViewById(R.id.project_count);
        }
    }
}
