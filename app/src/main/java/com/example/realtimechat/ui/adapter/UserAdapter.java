package com.example.realtimechat.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.realtimechat.R;
import com.example.realtimechat.data.model.UserProfile;
import com.example.realtimechat.databinding.ItemUserBinding;

import java.text.DateFormat;
import java.util.Date;

public final class UserAdapter extends ListAdapter<UserProfile, UserAdapter.VH> {
    public interface Listener {
        void onUserClicked(UserProfile user);
    }

    private final Listener listener;

    public UserAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemUserBinding binding = ItemUserBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        return new VH(binding, listener);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        holder.bind(getItem(position));
    }

    static final class VH extends RecyclerView.ViewHolder {
        private static final int[] AVATAR_COLORS = {
            0xFF007AFF, // Blue
            0xFF34C759, // Green
            0xFFFF9500, // Orange
            0xFFAF52DE, // Purple
            0xFFFF2D55, // Red
            0xFF5856D6, // Indigo
            0xFFFFCC00  // Yellow
        };

        private final ItemUserBinding binding;
        private final Listener listener;

        VH(ItemUserBinding binding, Listener listener) {
            super(binding.getRoot());
            this.binding = binding;
            this.listener = listener;
        }

        void bind(UserProfile user) {
            String name = user.displayName != null && !user.displayName.isEmpty() ? user.displayName : user.phoneNumber;
            binding.name.setText(name != null ? name : "");

            if (Boolean.TRUE.equals(user.online)) {
                binding.status.setText(binding.getRoot().getContext().getString(R.string.online));
            } else if (user.lastSeen != null) {
                Date date = user.lastSeen.toDate();
                String formatted = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(date);
                binding.status.setText(binding.getRoot().getContext().getString(R.string.last_seen, formatted));
            } else {
                binding.status.setText(binding.getRoot().getContext().getString(R.string.offline));
            }

            // Bind initials
            String initials = "";
            if (name != null && name.length() > 0) {
                initials = name.substring(0, 1).toUpperCase(java.util.Locale.getDefault());
            } else {
                initials = "?";
            }
            binding.tvInitials.setText(initials);

            // Generate name-derived color for initials circle background tint
            int colorIndex = Math.abs(name != null ? name.hashCode() : 0) % AVATAR_COLORS.length;
            int avatarColor = AVATAR_COLORS[colorIndex];
            binding.tvInitials.getBackground().setTint(avatarColor);

            if (user.profileImageUrl != null && !user.profileImageUrl.isEmpty()) {
                binding.ivAvatar.setVisibility(View.VISIBLE);
                binding.tvInitials.setVisibility(View.GONE);
                com.bumptech.glide.Glide.with(binding.getRoot().getContext())
                        .load(user.profileImageUrl)
                        .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL)
                        .into(binding.ivAvatar);
            } else {
                binding.ivAvatar.setVisibility(View.GONE);
                binding.tvInitials.setVisibility(View.VISIBLE);
            }

            // Bind online badge
            binding.onlineBadge.setVisibility(Boolean.TRUE.equals(user.online) ? View.VISIBLE : View.GONE);

            binding.getRoot().setOnClickListener(v -> {
                if (listener != null) {
                    listener.onUserClicked(user);
                }
            });
        }
    }

    private static final DiffUtil.ItemCallback<UserProfile> DIFF = new DiffUtil.ItemCallback<UserProfile>() {
        @Override
        public boolean areItemsTheSame(@NonNull UserProfile oldItem, @NonNull UserProfile newItem) {
            if (oldItem.uid == null) {
                return newItem.uid == null;
            }
            return oldItem.uid.equals(newItem.uid);
        }

        @Override
        public boolean areContentsTheSame(@NonNull UserProfile oldItem, @NonNull UserProfile newItem) {
            boolean sameOnline = oldItem.online == null ? newItem.online == null : oldItem.online.equals(newItem.online);
            boolean sameName = oldItem.displayName == null ? newItem.displayName == null : oldItem.displayName.equals(newItem.displayName);
            boolean samePhone = oldItem.phoneNumber == null ? newItem.phoneNumber == null : oldItem.phoneNumber.equals(newItem.phoneNumber);
            boolean sameLastSeen = oldItem.lastSeen == null ? newItem.lastSeen == null : oldItem.lastSeen.equals(newItem.lastSeen);
            boolean sameAvatar = oldItem.profileImageUrl == null ? newItem.profileImageUrl == null : oldItem.profileImageUrl.equals(newItem.profileImageUrl);
            return sameOnline && sameName && samePhone && sameLastSeen && sameAvatar;
        }
    };
}

