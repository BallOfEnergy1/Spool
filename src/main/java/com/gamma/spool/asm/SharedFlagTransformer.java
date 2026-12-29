package com.gamma.spool.asm;

import org.spongepowered.asm.lib.Opcodes;
import org.spongepowered.asm.lib.tree.AbstractInsnNode;
import org.spongepowered.asm.lib.tree.ClassNode;
import org.spongepowered.asm.lib.tree.FieldInsnNode;
import org.spongepowered.asm.lib.tree.InsnList;
import org.spongepowered.asm.lib.tree.InsnNode;
import org.spongepowered.asm.lib.tree.IntInsnNode;
import org.spongepowered.asm.lib.tree.MethodInsnNode;
import org.spongepowered.asm.lib.tree.MethodNode;

import com.gamma.gammalib.asm.interfaces.IMethodTransformer;
import com.gamma.spool.api.annotations.SkipSpoolASMChecks;
import com.gamma.spool.util.BlockScratch;
import com.gtnewhorizon.gtnhlib.asm.ClassConstantPoolParser;

/**
 * Many blocks set a static flag while they replace themselves, so they don't drop their items or destroy the rest of
 * their multiblock. With more than one thread, the flag of one block would also count for all others which are changed
 * at that moment, or be reset too early. This gives every thread its own flags, no matter which class uses them.
 *
 * @see BlockScratch#getFlag
 */
@SkipSpoolASMChecks(SkipSpoolASMChecks.SpoolASMCheck.ALL)
public class SharedFlagTransformer implements IMethodTransformer {

    private static final String SCRATCH = "com/gamma/spool/util/BlockScratch";
    private static final String HBM = "com/hbm/blocks/";
    private static final String PAM = "com/pam/harvestcraft/";
    private static final String VANILLA_FURNACE = "net/minecraft/block/BlockFurnace";

    private static class Flag {

        /** Ends with a slash if it's a whole package, as subclasses can also use the field with their own name. */
        final String owner;
        final String name;
        final boolean defaultValue;

        Flag(String owner, String name, boolean defaultValue) {
            this.owner = owner;
            this.name = name;
            this.defaultValue = defaultValue;
        }

        boolean matches(FieldInsnNode node) {
            return node.name.equals(name) && node.desc.equals("Z")
                && (owner.endsWith("/") ? node.owner.startsWith(owner) : node.owner.equals(owner));
        }
    }

    /** The index in here is the index of the flag. */
    private static final Flag[] FLAGS = {
        // Vanilla's own class has a mixin, this is for furnaces of mods which extend it. Has to be the first one.
        new Flag(VANILLA_FURNACE, "field_149934_M", false),
        // Every multiblock of HBM.
        new Flag("com/hbm/", "safeRem", false), new Flag(HBM + "machine/MachineRtgFurnace", "keepInventory", false),
        new Flag(HBM + "machine/MachineElectricFurnace", "keepInventory", false),
        new Flag(HBM + "machine/MachineBrickFurnace", "keepInventory", false),
        new Flag(HBM + "machine/MachineDiFurnace", "keepInventory", false),
        new Flag(HBM + "machine/MachineDiFurnaceRTG", "keepInventory", false),
        new Flag(HBM + "machine/SoyuzLauncher", "keepInventory", false),
        new Flag(HBM + "machine/BlockMassStorage", "dropInv", true),
        new Flag(HBM + "generic/BlockStorageCrate", "dropInv", true),
        new Flag(HBM + "network/pneumatic/PneumoStorageClutter", "dropInv", true),
        new Flag(HBM + "generic/BlockTallPlant", "detectCut", true),
        new Flag(HBM + "bomb/BlockChargeBase", "safe", false), new Flag(HBM + "bomb/Landmine", "safeMode", false),
        new Flag(HBM + "machine/DummyBlockBlast", "safeBreak", false),
        new Flag(HBM + "generic/BlockFenceGate", "interacting", false),
        new Flag(HBM + "machine/rbmk/RBMKBase", "dropLids", true),
        new Flag(HBM + "machine/rbmk/RBMKBase", "digamma", false), new Flag("com/hbm/", "explodeOnBroken", true),
        new Flag("com/hbm/tileentity/machine/TileEntityMachineAmmoPress", "recipeLock", false),
        new Flag("com/hbm/items/weapon/sedna/mods/XWeaponModManager", "changedMagState", false),
        new Flag(PAM + "BlockPamChurn", "field_149934_M", false),
        new Flag(PAM + "BlockPamOven", "field_149934_M", false),
        new Flag(PAM + "BlockPamQuern", "field_149934_M", false) };

    private static final ClassConstantPoolParser TARGETS = new ClassConstantPoolParser(
        "safeRem",
        "keepInventory",
        "dropInv",
        "detectCut",
        "safeMode",
        "safeBreak",
        "interacting",
        "dropLids",
        "explodeOnBroken",
        "recipeLock",
        "changedMagState",
        HBM + "machine/rbmk/RBMKBase",
        HBM + "bomb/BlockChargeBase",
        "field_149934_M");

    static {
        if (FLAGS.length > BlockScratch.FLAG_COUNT) throw new IllegalStateException("Too many flags.");
    }

    @Override
    public ClassConstantPoolParser getTargetClasses() {
        return TARGETS;
    }

    @Override
    public boolean transformMethodContents(String transformedName, ClassNode cn, MethodNode mn) {
        // The initial value is known already, and it would only be set for the thread which loads the class.
        if (mn.name.equals("<clinit>") || cn.name.equals(VANILLA_FURNACE)) return false;

        boolean changed = false;
        for (AbstractInsnNode node : mn.instructions.toArray()) {
            int opcode = node.getOpcode();
            if (opcode != Opcodes.GETSTATIC && opcode != Opcodes.PUTSTATIC) continue;

            for (int i = 0; i < FLAGS.length; i++) {
                if (!FLAGS[i].matches((FieldInsnNode) node)) continue;

                boolean get = opcode == Opcodes.GETSTATIC;
                InsnList list = new InsnList();
                list.add(new IntInsnNode(Opcodes.BIPUSH, i));
                list.add(new InsnNode(FLAGS[i].defaultValue ? Opcodes.ICONST_1 : Opcodes.ICONST_0));
                list.add(
                    new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        SCRATCH,
                        get ? "getFlag" : "setFlag",
                        get ? "(IZ)Z" : "(ZIZ)V",
                        false));
                mn.instructions.insertBefore(node, list);
                mn.instructions.remove(node);
                changed = true;
                break;
            }
        }
        return changed;
    }
}
