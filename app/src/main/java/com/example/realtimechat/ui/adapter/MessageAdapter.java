package com.example.realtimechat.ui.adapter;

import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.realtimechat.data.model.ChatMessage;
import com.example.realtimechat.databinding.ItemMessageIncomingBinding;
import com.example.realtimechat.databinding.ItemMessageOutgoingBinding;

import java.text.DateFormat;
import java.util.Date;

public final class MessageAdapter extends ListAdapter<ChatMessage, RecyclerView.ViewHolder> {
    private static final int TYPE_INCOMING = 1;
    private static final int TYPE_OUTGOING = 2;

    private final String myUid;

    public MessageAdapter(String myUid) {
        super(DIFF);
        this.myUid = myUid;
    }

    @Override
    public int getItemViewType(int position) {
        ChatMessage message = getItem(position);
        if (message != null && myUid != null && myUid.equals(message.senderId)) {
            return TYPE_OUTGOING;
        }
        return TYPE_INCOMING;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_OUTGOING) {
            ItemMessageOutgoingBinding binding = ItemMessageOutgoingBinding.inflate(inflater, parent, false);
            return new OutgoingVH(binding);
        }
        ItemMessageIncomingBinding binding = ItemMessageIncomingBinding.inflate(inflater, parent, false);
        return new IncomingVH(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ChatMessage message = getItem(position);
        if (holder instanceof IncomingVH) {
            ((IncomingVH) holder).bind(message);
        } else if (holder instanceof OutgoingVH) {
            ((OutgoingVH) holder).bind(message);
        }
    }

    private static void bindCommon(View root, View textView, View imageView, View timeView, ChatMessage message) {
        String text = message != null ? message.text : null;
        String imageUrl = message != null ? message.imageUrl : null;

        if (textView instanceof android.widget.TextView) {
            android.widget.TextView tv = (android.widget.TextView) textView;
            if (text != null && !text.isEmpty()) {
                tv.setVisibility(View.VISIBLE);
                tv.setText(text);
            } else {
                tv.setVisibility(View.GONE);
                tv.setText("");
            }
        }

        if (imageView instanceof android.widget.ImageView) {
            android.widget.ImageView iv = (android.widget.ImageView) imageView;
            if (imageUrl != null && !imageUrl.isEmpty()) {
                iv.setVisibility(View.VISIBLE);
                Glide.with(root)
                        .load(imageUrl)
                        .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                        .placeholder(new ColorDrawable(0x22000000))
                        .into(iv);
            } else {
                iv.setVisibility(View.GONE);
                iv.setImageDrawable(null);
            }
        }

        if (timeView instanceof android.widget.TextView) {
            android.widget.TextView tv = (android.widget.TextView) timeView;
            if (message != null && message.createdAt != null) {
                Date date = message.createdAt.toDate();
                String formatted = DateFormat.getTimeInstance(DateFormat.SHORT).format(date);
                tv.setText(formatted);
            } else {
                tv.setText("");
            }
        }
    }

    static final class IncomingVH extends RecyclerView.ViewHolder {
        private final ItemMessageIncomingBinding binding;

        IncomingVH(ItemMessageIncomingBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(ChatMessage message) {
            bindCommon(binding.getRoot(), binding.tvMessage, binding.ivMessageImage, binding.tvTimestamp, message);
        }
    }

    static final class OutgoingVH extends RecyclerView.ViewHolder {
        private final ItemMessageOutgoingBinding binding;

        OutgoingVH(ItemMessageOutgoingBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(ChatMessage message) {
            bindCommon(binding.getRoot(), binding.tvMessage, binding.ivMessageImage, binding.tvTimestamp, message);
            if (message != null) {
                if (message.seenAt != null) {
                    binding.ivStatusCheck.setImageResource(com.example.realtimechat.R.drawable.ic_check_double);
                } else {
                    binding.ivStatusCheck.setImageResource(com.example.realtimechat.R.drawable.ic_check_single);
                }
            }
        }
    }

    private static final DiffUtil.ItemCallback<ChatMessage> DIFF = new DiffUtil.ItemCallback<ChatMessage>() {
        @Override
        public boolean areItemsTheSame(@NonNull ChatMessage oldItem, @NonNull ChatMessage newItem) {
            if (oldItem.id == null) {
                return newItem.id == null;
            }
            return oldItem.id.equals(newItem.id);
        }

        @Override
        public boolean areContentsTheSame(@NonNull ChatMessage oldItem, @NonNull ChatMessage newItem) {
            boolean sameText = oldItem.text == null ? newItem.text == null : oldItem.text.equals(newItem.text);
            boolean sameImage = oldItem.imageUrl == null ? newItem.imageUrl == null : oldItem.imageUrl.equals(newItem.imageUrl);
            boolean sameSeen = oldItem.seenAt == null ? newItem.seenAt == null : oldItem.seenAt.equals(newItem.seenAt);
            return sameText && sameImage && sameSeen;
        }
    };
}

