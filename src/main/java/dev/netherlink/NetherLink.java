package dev.netherlink;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;

import java.util.*;

public class NetherLink extends JavaPlugin implements Listener {
    private final Map<UUID, String> selected = new HashMap<>();

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
    }

    @EventHandler
    public void onClick(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (e.getHand() != EquipmentSlot.HAND || p.getGameMode() != GameMode.ADVENTURE) return;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.RIGHT_CLICK_AIR) return;

        Block block = p.getTargetBlockExact(5);
        if (block == null || block.getType() != Material.NETHER_PORTAL) return;
        String id = key(anchor(portal(block)));

        if (p.isSneaking()) {
            unlink(id);
            saveConfig();
            selected.remove(p.getUniqueId());
            p.sendMessage("§ePortal unlinked.");
            return;
        }

        String first = selected.get(p.getUniqueId());
        if (first == null) {
            selected.put(p.getUniqueId(), id);
            p.sendMessage("§aFirst portal selected. Now right click the second one.");
        } else if (!first.equals(id)) {
            unlink(first);
            unlink(id);
            getConfig().set("links." + first, id);
            getConfig().set("links." + id, first);
            saveConfig();
            selected.remove(p.getUniqueId());
            p.sendMessage("§aPortals linked!");
        }
    }

    @EventHandler
    public void onPortal(PlayerPortalEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.NETHER_PORTAL) return;
        Player p = e.getPlayer();
        Block inside = touching(p);
        if (inside == null) return;

        String target = getConfig().getString("links." + key(anchor(portal(inside))));
        if (target == null) return; // not linked: normal nether portal

        e.setCancelled(true);
        String[] s = target.split(",");
        World world = Bukkit.getWorld(s[0]);
        Block dest = world == null ? null
                : world.getBlockAt(Integer.parseInt(s[1]), Integer.parseInt(s[2]), Integer.parseInt(s[3]));
        if (dest == null || dest.getType() != Material.NETHER_PORTAL) {
            p.sendMessage("§cThe linked portal is gone.");
            return;
        }

        // arrive in the middle of the bottom row
        int bottomY = dest.getY();
        List<Block> bottom = portal(dest).stream().filter(b -> b.getY() == bottomY)
                .sorted(Comparator.comparingInt((Block b) -> b.getX() + b.getZ())).toList();
        Location to = bottom.get(bottom.size() / 2).getLocation().add(0.5, 0, 0.5);
        to.setYaw(p.getLocation().getYaw());
        to.setPitch(p.getLocation().getPitch());

        getServer().getScheduler().runTask(this, () -> {
            p.teleport(to);
            p.setPortalCooldown(100);
        });
    }

    private void unlink(String id) {
        String other = getConfig().getString("links." + id);
        if (other != null) getConfig().set("links." + other, null);
        getConfig().set("links." + id, null);
    }

    private Block touching(Player p) {
        BoundingBox box = p.getBoundingBox().expand(0.1);
        for (int x = (int) Math.floor(box.getMinX()); x <= (int) Math.floor(box.getMaxX()); x++)
            for (int y = (int) Math.floor(box.getMinY()); y <= (int) Math.floor(box.getMaxY()); y++)
                for (int z = (int) Math.floor(box.getMinZ()); z <= (int) Math.floor(box.getMaxZ()); z++) {
                    Block b = p.getWorld().getBlockAt(x, y, z);
                    if (b.getType() == Material.NETHER_PORTAL) return b;
                }
        return null;
    }

    // every portal block connected to this one
    private Set<Block> portal(Block start) {
        Set<Block> found = new HashSet<>();
        Deque<Block> queue = new ArrayDeque<>(List.of(start));
        BlockFace[] faces = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH,
                BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
        while (!queue.isEmpty() && found.size() < 500) {
            Block b = queue.pop();
            if (b.getType() != Material.NETHER_PORTAL || !found.add(b)) continue;
            for (BlockFace f : faces) queue.add(b.getRelative(f));
        }
        return found;
    }

    private Block anchor(Set<Block> blocks) {
        return blocks.stream().min(Comparator.comparingInt(Block::getY)
                .thenComparingInt(Block::getX).thenComparingInt(Block::getZ)).orElseThrow();
    }

    private String key(Block b) {
        return b.getWorld().getName() + "," + b.getX() + "," + b.getY() + "," + b.getZ();
    }
}
