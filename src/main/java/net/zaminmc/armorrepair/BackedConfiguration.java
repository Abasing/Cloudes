package net.zaminmc.armorrepair;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

/**
 * v4.6.3: a {@link Configuration} whose every {@link #save()} refreshes the
 * crash-safe backup (see {@link ConfigBackup}). The mod owns exactly one
 * live instance per config file (the main config and the profile file), so
 * overriding save() here covers every writer - the runtime setters, the
 * AimHelper GUI and commands, the QoL toggles - without each of them having
 * to remember the backup call. The backup is only refreshed when the file
 * that was just written still validates, so a torn or failed write can never
 * replace the last known-good backup.
 */
public final class BackedConfiguration extends Configuration {

    private final String[] requiredCategories;

    /**
     * @param file the config file to load (and back up on save)
     * @param requiredCategories categories the file must contain to count as
     *        intact - the main config needs "general" and "aimhelper", the
     *        profile file "profile"
     */
    public BackedConfiguration(File file, String... requiredCategories) {
        super(file);
        this.requiredCategories = requiredCategories;
    }

    @Override
    public void save() {
        super.save();
        if (!ConfigBackup.refresh(getConfigFile(), requiredCategories)) {
            ArmorRepair.LOGGER.warn("[config] the backup for "
                    + getConfigFile().getName()
                    + " was not refreshed - the written file did not validate;"
                    + " the previous backup stays");
        }
    }
}
