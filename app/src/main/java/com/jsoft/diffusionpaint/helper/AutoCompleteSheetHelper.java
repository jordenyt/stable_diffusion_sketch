package com.jsoft.diffusionpaint.helper;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.Gson;
import com.jsoft.diffusionpaint.R;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Material 3 bottom sheet for managing auto-complete phrases (add, edit, remove/undo, filter, bulk edit). */
public final class AutoCompleteSheetHelper {

    public static final String PREF_KEY = "autoCompletePhrases";
    private static final int SEARCH_THRESHOLD = 6;

    private AutoCompleteSheetHelper() {}

    public static List<String> loadPhrases(SharedPreferences prefs) {
        List<String> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(PREF_KEY, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String value = arr.optString(i, "").trim();
                if (!value.isEmpty()) {
                    list.add(value);
                }
            }
        } catch (JSONException ignored) {}
        return list;
    }

    public static List<String> parseBulkText(String text) {
        List<String> result = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return result;
        }
        Set<String> seen = new LinkedHashSet<>();
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String key = trimmed.toLowerCase(Locale.ROOT);
            if (seen.add(key)) {
                result.add(trimmed);
            }
        }
        return result;
    }

    public static String formatBulkText(List<String> phrases) {
        if (phrases == null || phrases.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < phrases.size(); i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(phrases.get(i));
        }
        return sb.toString();
    }

    public static int findDuplicateIndex(List<String> phrases, String candidate, int ignoreIndex) {
        if (phrases == null || candidate == null) {
            return -1;
        }
        String target = candidate.trim().toLowerCase(Locale.ROOT);
        if (target.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < phrases.size(); i++) {
            if (i == ignoreIndex) {
                continue;
            }
            String existing = phrases.get(i);
            if (existing != null && existing.trim().toLowerCase(Locale.ROOT).equals(target)) {
                return i;
            }
        }
        return -1;
    }

    public static String formatSummary(List<String> phrases) {
        if (phrases == null || phrases.isEmpty()) {
            return "No phrases yet";
        }
        if (phrases.size() == 1) {
            return "1 phrase · " + phrases.get(0);
        }
        String preview = phrases.get(0) + ", " + phrases.get(1);
        if (phrases.size() > 2) {
            preview += "…";
        }
        return phrases.size() + " phrases · " + preview;
    }

    public static BottomSheetDialog show(Context context, SharedPreferences prefs, Runnable onSaved) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View sheetView = LayoutInflater.from(context).inflate(R.layout.bottom_sheet_autocomplete, null);
        dialog.setContentView(sheetView);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        PromptSheetHelper.expandOnShow(dialog);

        new SheetController(context, prefs, dialog, sheetView, onSaved).bind();
        dialog.show();
        return dialog;
    }

    private static final class SheetController {
        private final Context context;
        private final SharedPreferences prefs;
        private final BottomSheetDialog dialog;
        private final Runnable onSaved;

        private final List<String> phrases;
        private final List<Integer> visibleIndices = new ArrayList<>();

        private int editingIndex = -1;
        private boolean bulkMode = false;
        private String currentQuery = "";
        private String lastRemovedPhrase = null;
        private int lastRemovedIndex = -1;

        private final TextView countBadge;
        private final View sheetRoot;
        private final View dragHandle;
        private final MaterialButton btnToggleMode;
        private final View listModeContainer;
        private final View bulkModeContainer;

        private final TextInputLayout phraseInputLayout;
        private final TextInputEditText phraseInput;
        private final MaterialButton btnCommitPhrase;
        private final MaterialButton btnCancelEdit;

        private final TextInputLayout searchInputLayout;
        private final TextInputEditText searchInput;

        private final RecyclerView recyclerView;
        private final View emptyStateContainer;
        private final TextView emptyTitle;
        private final TextView emptySubtitle;

        private final View undoBanner;
        private final TextView undoMessage;
        private final MaterialButton btnUndoRemove;

        private final TextInputEditText bulkInput;
        private final MaterialButton btnCancel;
        private final MaterialButton btnSave;

        private final PhraseAdapter adapter;

        SheetController(Context context, SharedPreferences prefs, BottomSheetDialog dialog, View root, Runnable onSaved) {
            this.context = context;
            this.prefs = prefs;
            this.dialog = dialog;
            this.onSaved = onSaved;
            this.phrases = loadPhrases(prefs);

            sheetRoot = root.findViewById(R.id.autocomplete_sheet_root);
            dragHandle = root.findViewById(R.id.sheet_drag_handle);
            countBadge = root.findViewById(R.id.phrase_count_badge);
            btnToggleMode = root.findViewById(R.id.btn_toggle_mode);
            listModeContainer = root.findViewById(R.id.list_mode_container);
            bulkModeContainer = root.findViewById(R.id.bulk_mode_container);

            phraseInputLayout = root.findViewById(R.id.phrase_input_layout);
            phraseInput = root.findViewById(R.id.phrase_input);
            btnCommitPhrase = root.findViewById(R.id.btn_commit_phrase);
            btnCancelEdit = root.findViewById(R.id.btn_cancel_edit);

            searchInputLayout = root.findViewById(R.id.search_input_layout);
            searchInput = root.findViewById(R.id.search_input);

            recyclerView = root.findViewById(R.id.phrase_recycler);
            emptyStateContainer = root.findViewById(R.id.empty_state_container);
            emptyTitle = root.findViewById(R.id.empty_title);
            emptySubtitle = root.findViewById(R.id.empty_subtitle);

            undoBanner = root.findViewById(R.id.undo_banner);
            undoMessage = root.findViewById(R.id.undo_message);
            btnUndoRemove = root.findViewById(R.id.btn_undo_remove);

            bulkInput = root.findViewById(R.id.bulk_input);
            btnCancel = root.findViewById(R.id.btn_cancel);
            btnSave = root.findViewById(R.id.btn_save);

            adapter = new PhraseAdapter();
        }

        void bind() {
            int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
            boolean compactHeight = screenHeight < dp(540);
            if (compactHeight) {
                dragHandle.setVisibility(View.GONE);
                sheetRoot.setPadding(dp(20), dp(14), dp(20), dp(14));
                bulkInput.setMaxLines(5);
                bulkInput.setMinLines(3);
            }
            int maxListHeight = compactHeight
                    ? Math.max(dp(72), screenHeight - dp(310))
                    : Math.min(dp(360), Math.max(dp(150), (int) (screenHeight * 0.40f)));
            ViewGroup.LayoutParams lp = recyclerView.getLayoutParams();
            if (lp instanceof ConstraintLayout.LayoutParams) {
                ((ConstraintLayout.LayoutParams) lp).matchConstraintMaxHeight = maxListHeight;
                recyclerView.setLayoutParams(lp);
            }

            recyclerView.setLayoutManager(new LinearLayoutManager(context));
            recyclerView.setAdapter(adapter);

            phraseInput.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (phraseInputLayout.getError() != null) {
                        phraseInputLayout.setError(null);
                    }
                }
                @Override public void afterTextChanged(Editable s) {}
            });

            phraseInput.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    commitComposer();
                    return true;
                }
                return false;
            });

            phraseInput.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN) {
                    commitComposer();
                    return true;
                }
                return false;
            });

            searchInput.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    currentQuery = s == null ? "" : s.toString().trim();
                    refreshList();
                }
                @Override public void afterTextChanged(Editable s) {}
            });

            btnCommitPhrase.setOnClickListener(v -> commitComposer());
            btnCancelEdit.setOnClickListener(v -> exitEditMode(true));
            btnUndoRemove.setOnClickListener(v -> undoLastRemove());
            btnToggleMode.setOnClickListener(v -> toggleBulkMode());
            btnCancel.setOnClickListener(v -> dialog.dismiss());
            btnSave.setOnClickListener(v -> saveAndDismiss());

            updateComposerStyle();
            refreshList();
        }

        private boolean commitComposer() {
            String raw = phraseInput.getText() == null ? "" : phraseInput.getText().toString();
            String candidate = raw.replace('\r', ' ').replace('\n', ' ').trim();
            if (TextUtils.isEmpty(candidate)) {
                return true;
            }

            int dupIdx = findDuplicateIndex(phrases, candidate, editingIndex);
            if (dupIdx != -1) {
                phraseInputLayout.setError(context.getString(R.string.autocomplete_duplicate_error));
                int visiblePos = visibleIndices.indexOf(dupIdx);
                if (visiblePos != -1) {
                    recyclerView.smoothScrollToPosition(visiblePos);
                }
                return false;
            }

            phraseInputLayout.setError(null);
            if (editingIndex >= 0 && editingIndex < phrases.size()) {
                phrases.set(editingIndex, candidate);
                int updatedIndex = editingIndex;
                exitEditMode(true);
                refreshList();
                int visiblePos = visibleIndices.indexOf(updatedIndex);
                if (visiblePos != -1) {
                    recyclerView.smoothScrollToPosition(visiblePos);
                }
            } else {
                phrases.add(0, candidate);
                phraseInput.setText("");
                if (!currentQuery.isEmpty() && !candidate.toLowerCase(Locale.ROOT).contains(currentQuery.toLowerCase(Locale.ROOT))) {
                    currentQuery = "";
                    searchInput.setText("");
                }
                refreshList();
                recyclerView.scrollToPosition(0);
            }
            return true;
        }

        private void enterEditMode(int actualIndex) {
            if (actualIndex < 0 || actualIndex >= phrases.size()) {
                return;
            }
            editingIndex = actualIndex;
            String value = phrases.get(actualIndex);
            phraseInputLayout.setError(null);
            phraseInput.setText(value);
            if (phraseInput.getText() != null) {
                phraseInput.setSelection(phraseInput.getText().length());
            }
            updateComposerStyle();
            adapter.notifyDataSetChanged();
            phraseInput.requestFocus();
            showKeyboard(phraseInput);
        }

        private void exitEditMode(boolean clearInput) {
            editingIndex = -1;
            phraseInputLayout.setError(null);
            if (clearInput) {
                phraseInput.setText("");
            }
            updateComposerStyle();
            adapter.notifyDataSetChanged();
        }

        private void updateComposerStyle() {
            boolean editing = editingIndex >= 0;
            phraseInputLayout.setHint(context.getString(
                    editing ? R.string.autocomplete_edit_hint : R.string.autocomplete_add_hint));
            phraseInputLayout.setHelperText(editing
                    ? context.getString(R.string.autocomplete_editing_helper) : null);
            btnCancelEdit.setVisibility(editing ? View.VISIBLE : View.GONE);
            btnCommitPhrase.setIcon(ContextCompat.getDrawable(
                    context, editing ? R.drawable.ic_check : R.drawable.ic_input_add));
            btnCommitPhrase.setContentDescription(context.getString(
                    editing ? R.string.autocomplete_update_desc : R.string.autocomplete_add_desc));

            int bgColor = resolveAttrColor(editing
                    ? com.google.android.material.R.attr.colorPrimary
                    : com.google.android.material.R.attr.colorSecondaryContainer);
            int fgColor = resolveAttrColor(editing
                    ? com.google.android.material.R.attr.colorOnPrimary
                    : com.google.android.material.R.attr.colorOnSecondaryContainer);
            btnCommitPhrase.setBackgroundTintList(ColorStateList.valueOf(bgColor));
            btnCommitPhrase.setIconTint(ColorStateList.valueOf(fgColor));
        }

        private void removePhrase(int actualIndex) {
            if (actualIndex < 0 || actualIndex >= phrases.size()) {
                return;
            }
            lastRemovedPhrase = phrases.remove(actualIndex);
            lastRemovedIndex = actualIndex;

            if (editingIndex == actualIndex) {
                exitEditMode(true);
            } else if (editingIndex > actualIndex) {
                editingIndex--;
            }

            undoMessage.setText("Removed \"" + lastRemovedPhrase + "\"");
            undoBanner.setVisibility(View.VISIBLE);
            refreshList();
        }

        private void undoLastRemove() {
            if (lastRemovedPhrase == null) {
                return;
            }
            int insertAt = Math.max(0, Math.min(lastRemovedIndex, phrases.size()));
            phrases.add(insertAt, lastRemovedPhrase);
            lastRemovedPhrase = null;
            lastRemovedIndex = -1;
            undoBanner.setVisibility(View.GONE);
            refreshList();
            int visiblePos = visibleIndices.indexOf(insertAt);
            if (visiblePos != -1) {
                recyclerView.smoothScrollToPosition(visiblePos);
            }
        }

        private void toggleBulkMode() {
            if (!bulkMode) {
                if (editingIndex >= 0) {
                    exitEditMode(true);
                }
                bulkInput.setText(formatBulkText(phrases));
                bulkMode = true;
                listModeContainer.setVisibility(View.GONE);
                undoBanner.setVisibility(View.GONE);
                bulkModeContainer.setVisibility(View.VISIBLE);
                btnToggleMode.setText(R.string.autocomplete_list_mode);
                bulkInput.requestFocus();
                if (bulkInput.getText() != null) {
                    bulkInput.setSelection(bulkInput.getText().length());
                }
            } else {
                String rawBulk = bulkInput.getText() == null ? "" : bulkInput.getText().toString();
                phrases.clear();
                phrases.addAll(parseBulkText(rawBulk));
                bulkMode = false;
                bulkModeContainer.setVisibility(View.GONE);
                listModeContainer.setVisibility(View.VISIBLE);
                btnToggleMode.setText(R.string.autocomplete_bulk_mode);
                refreshList();
            }
        }

        private void saveAndDismiss() {
            if (bulkMode) {
                String rawBulk = bulkInput.getText() == null ? "" : bulkInput.getText().toString();
                phrases.clear();
                phrases.addAll(parseBulkText(rawBulk));
            } else {
                String pending = phraseInput.getText() == null ? "" : phraseInput.getText().toString().trim();
                if (!pending.isEmpty()) {
                    if (!commitComposer()) {
                        return;
                    }
                }
            }

            prefs.edit()
                    .putString(PREF_KEY, new Gson().toJson(phrases))
                    .apply();
            if (onSaved != null) {
                onSaved.run();
            }
            dialog.dismiss();
        }

        private void refreshList() {
            countBadge.setText(String.valueOf(phrases.size()));
            boolean showSearch = phrases.size() >= SEARCH_THRESHOLD || !currentQuery.isEmpty();
            searchInputLayout.setVisibility(showSearch ? View.VISIBLE : View.GONE);

            visibleIndices.clear();
            String q = currentQuery.toLowerCase(Locale.ROOT);
            for (int i = 0; i < phrases.size(); i++) {
                if (q.isEmpty() || phrases.get(i).toLowerCase(Locale.ROOT).contains(q)) {
                    visibleIndices.add(i);
                }
            }

            if (visibleIndices.isEmpty()) {
                recyclerView.setVisibility(View.GONE);
                emptyStateContainer.setVisibility(View.VISIBLE);
                if (phrases.isEmpty()) {
                    emptyTitle.setText(R.string.autocomplete_empty_title);
                    emptySubtitle.setText(R.string.autocomplete_empty_subtitle);
                    emptySubtitle.setVisibility(View.VISIBLE);
                } else {
                    emptyTitle.setText(R.string.autocomplete_no_matches);
                    emptySubtitle.setVisibility(View.GONE);
                }
            } else {
                emptyStateContainer.setVisibility(View.GONE);
                recyclerView.setVisibility(View.VISIBLE);
            }
            adapter.notifyDataSetChanged();
        }

        private void showKeyboard(View target) {
            target.post(() -> {
                InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }

        private int dp(int value) {
            return Math.round(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
        }

        private int resolveAttrColor(int attr) {
            TypedValue tv = new TypedValue();
            context.getTheme().resolveAttribute(attr, tv, true);
            return tv.data;
        }

        private final class PhraseAdapter extends RecyclerView.Adapter<PhraseViewHolder> {
            @NonNull
            @Override
            public PhraseViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                View v = LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_autocomplete_phrase, parent, false);
                return new PhraseViewHolder(v);
            }

            @Override
            public void onBindViewHolder(@NonNull PhraseViewHolder holder, int position) {
                int actualIndex = visibleIndices.get(position);
                String phrase = phrases.get(actualIndex);
                boolean isEditing = actualIndex == editingIndex;

                holder.phraseText.setText(phrase);
                holder.card.setStrokeColor(resolveAttrColor(isEditing
                        ? com.google.android.material.R.attr.colorPrimary
                        : com.google.android.material.R.attr.colorOutlineVariant));
                holder.card.setStrokeWidth(dp(isEditing ? 2 : 1));
                holder.card.setCardBackgroundColor(resolveAttrColor(isEditing
                        ? com.google.android.material.R.attr.colorPrimaryContainer
                        : com.google.android.material.R.attr.colorSurfaceContainerLowest));

                holder.card.setOnClickListener(v -> enterEditMode(actualIndex));
                holder.btnEdit.setOnClickListener(v -> enterEditMode(actualIndex));
                holder.btnRemove.setOnClickListener(v -> removePhrase(actualIndex));
            }

            @Override
            public int getItemCount() {
                return visibleIndices.size();
            }
        }
    }

    private static final class PhraseViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final TextView phraseText;
        final ImageButton btnEdit;
        final ImageButton btnRemove;

        PhraseViewHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.phrase_card);
            phraseText = itemView.findViewById(R.id.phrase_text);
            btnEdit = itemView.findViewById(R.id.btn_edit_phrase);
            btnRemove = itemView.findViewById(R.id.btn_remove_phrase);
        }
    }
}
