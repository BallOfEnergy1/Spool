package com.gamma.spool.asm;

import java.io.IOException;
import java.util.ArrayList;

import org.spongepowered.asm.lib.ClassReader;
import org.spongepowered.asm.lib.Opcodes;
import org.spongepowered.asm.lib.Type;
import org.spongepowered.asm.lib.tree.AbstractInsnNode;
import org.spongepowered.asm.lib.tree.AnnotationNode;
import org.spongepowered.asm.lib.tree.ClassNode;
import org.spongepowered.asm.lib.tree.FieldInsnNode;
import org.spongepowered.asm.lib.tree.FieldNode;
import org.spongepowered.asm.lib.tree.InsnList;
import org.spongepowered.asm.lib.tree.InsnNode;
import org.spongepowered.asm.lib.tree.JumpInsnNode;
import org.spongepowered.asm.lib.tree.LabelNode;
import org.spongepowered.asm.lib.tree.LocalVariableNode;
import org.spongepowered.asm.lib.tree.MethodInsnNode;
import org.spongepowered.asm.lib.tree.MethodNode;
import org.spongepowered.asm.lib.tree.TryCatchBlockNode;
import org.spongepowered.asm.lib.tree.VarInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.obfuscation.mapping.mcp.MappingFieldSrg;
import org.spongepowered.asm.util.Bytecode;

import com.gamma.gammalib.asm.util.ObfuscatedClassHandler;
import com.gamma.spool.asm.checks.UnsafeIterationHandler;
import com.gamma.spool.core.SpoolCoreMod;
import com.gamma.spool.core.SpoolLogger;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;

public class SynchronizationInjectionHelper {

    public static void injectSynchronization(UnsafeIterationHandler.IteratorDescriptor iteratorDesc) {
        final MethodNode methodNode = iteratorDesc.methodInfo()
            .methodNode();
        AbstractInsnNode startIteratorNode = iteratorDesc.start();
        Int2ObjectMap<LocalVariableNode> localsMap = iteratorDesc.methodInfo()
            .localsMap();

        int localIndex = methodNode.maxLocals; // Be safe and make sure we don't override any locals (bad).
        while (localsMap.containsKey(localIndex)) {
            localIndex++; // This will be set to the lowest unused local value.
        }

        int monitorIndexErr = localIndex;
        do {
            monitorIndexErr++; // This will be set to the lowest unused local value (after `monitorIndex`)
        } while (localsMap.containsKey(monitorIndexErr));

        // Create all labels first
        LabelNode localStartLabel = new LabelNode();
        LabelNode monitorEnterLabelNode = new LabelNode();
        LabelNode iteratorExitLabelNode = new LabelNode();
        LabelNode exitLabelNode = new LabelNode();
        LabelNode handlerLabelNode = new LabelNode();
        LabelNode endLabelNode = new LabelNode();

        InsnList injectedBefore = new InsnList();

        injectedBefore.add(localStartLabel);
        injectedBefore.add(new VarInsnNode(Opcodes.ASTORE, localIndex));
        injectedBefore.add(new VarInsnNode(Opcodes.ALOAD, localIndex));
        injectedBefore.add(new InsnNode(Opcodes.MONITORENTER));
        injectedBefore.add(monitorEnterLabelNode);
        injectedBefore.add(new VarInsnNode(Opcodes.ALOAD, localIndex));

        AbstractInsnNode endIteratorNode = iteratorDesc.end();

        InsnList injectedAfter = new InsnList();

        injectedAfter.add(iteratorExitLabelNode);
        injectedAfter.add(new VarInsnNode(Opcodes.ALOAD, localIndex));
        injectedAfter.add(new InsnNode(Opcodes.MONITOREXIT));
        injectedAfter.add(exitLabelNode);
        injectedAfter.add(new JumpInsnNode(Opcodes.GOTO, endLabelNode));

        // Exception handler
        injectedAfter.add(handlerLabelNode);
        injectedAfter.add(new VarInsnNode(Opcodes.ASTORE, monitorIndexErr));
        injectedAfter.add(new VarInsnNode(Opcodes.ALOAD, localIndex));
        injectedAfter.add(new InsnNode(Opcodes.MONITOREXIT));
        injectedAfter.add(new VarInsnNode(Opcodes.ALOAD, monitorIndexErr));
        injectedAfter.add(new InsnNode(Opcodes.ATHROW));
        injectedAfter.add(endLabelNode);

        TryCatchBlockNode tryCatchBlockNode = new TryCatchBlockNode(
            monitorEnterLabelNode,
            exitLabelNode,
            handlerLabelNode,
            null);

        synchronized (methodNode) {
            // Inject before iterator
            methodNode.instructions.insertBefore(startIteratorNode, injectedBefore);
            // Inject after iterator
            methodNode.instructions.insertBefore(endIteratorNode, injectedAfter);

            // Fix Java optimization for combined labels for multiple sequential comparisons.
            // Effectively takes the comparison node for the iterator and replaces it to
            // point to one of our labels.
            AbstractInsnNode previousNode = iteratorDesc.comparisonNode();
            methodNode.instructions
                .insert(previousNode, new JumpInsnNode(previousNode.getOpcode(), iteratorExitLabelNode));
            methodNode.instructions.remove(previousNode);

            // Add exception handler to method
            methodNode.tryCatchBlocks.add(tryCatchBlockNode);

            // Add local variables.
            methodNode.localVariables.add(
                new LocalVariableNode(
                    "spool$unsafeItr$throwable",
                    "Ljava/lang/Throwable;",
                    null,
                    handlerLabelNode,
                    endLabelNode,
                    monitorIndexErr));

            methodNode.localVariables.add(
                new LocalVariableNode(
                    "spool$unsafeItr$toIterate",
                    "Ljava/util/List;",
                    null,
                    localStartLabel,
                    endLabelNode,
                    localIndex));
        }

        // CLEANUP
        iteratorDesc.rebuilder()
            .cleanCache();
    }

    public static void onMixinPostApply(ClassNode classNode, IMixinInfo mixinInfo) {
        // Process methods.
        for (MethodNode mixinMethodNode : mixinInfo.getClassNode(0).methods) {
            for (MethodNode targetMethodNode : classNode.methods) {
                if (!mixinMethodNode.name.equals(targetMethodNode.name)
                    || !mixinMethodNode.desc.equals(targetMethodNode.desc)) continue;
                String lockMethod = getLockMethod(mixinMethodNode);
                if (lockMethod != null) injectLock(classNode, targetMethodNode, lockMethod);

                String[] fieldDescriptors = hasSynchronizeAnnotation(mixinMethodNode);
                if (fieldDescriptors == null) continue;
                for (String fieldDescriptor : fieldDescriptors) {
                    if (fieldDescriptor == null || fieldDescriptor.isEmpty()) continue;
                    SpoolLogger.logger.debug(
                        "Spool beginning synchronization injection for " + mixinMethodNode.name
                            + " on "
                            + fieldDescriptor);
                    injectSynchronization(classNode, targetMethodNode, fieldDescriptor);
                    SpoolLogger.logger.debug(
                        "Spool finished synchronization injection for " + mixinMethodNode.name
                            + " on "
                            + fieldDescriptor);
                }
            }
        }
    }

    private static String[] hasSynchronizeAnnotation(MethodNode methodNode) {
        if (methodNode.visibleAnnotations != null) {
            for (AnnotationNode annotationNode : methodNode.visibleAnnotations) {
                if ("Lcom/gamma/spool/api/annotations/Synchronize;".equals(annotationNode.desc)) {
                    return getAnnotationValue(annotationNode);
                }
            }
        }
        return null;
    }

    private static String[] getAnnotationValue(AnnotationNode annotationNode) {
        if (annotationNode.values == null) {
            return null;
        }
        for (int i = 0; i < annotationNode.values.size(); i += 2) {
            if ("on".equals(annotationNode.values.get(i))) {
                // noinspection unchecked
                return ((ArrayList<String>) annotationNode.values.get(i + 1)).toArray(new String[0]);
            }
        }
        return null;
    }

    /** @return the value of {@link com.gamma.spool.api.annotations.Synchronize#lock}, or null if there is none. */
    private static String getLockMethod(MethodNode methodNode) {
        if (methodNode.visibleAnnotations == null) return null;
        for (AnnotationNode annotationNode : methodNode.visibleAnnotations) {
            if (!"Lcom/gamma/spool/api/annotations/Synchronize;".equals(annotationNode.desc)
                || annotationNode.values == null) continue;
            for (int i = 0; i < annotationNode.values.size(); i += 2) {
                if ("lock".equals(annotationNode.values.get(i))) {
                    String name = (String) annotationNode.values.get(i + 1);
                    return name.isEmpty() ? null : name;
                }
            }
        }
        return null;
    }

    /**
     * Turns the method into this:
     *
     * <pre>
     * 
     * {
     *     &#64;code
     *     Lock lock = lockMethod(arguments);
     *     try {
     *         // original method contents
     *     } finally {
     *         if (lock != null) lock.unlock();
     *     }
     * }
     * </pre>
     */
    private static void injectLock(ClassNode classNode, MethodNode targetNode, String lockMethodName) {
        MethodNode lockMethod = null;
        for (MethodNode method : classNode.methods) if (method.name.equals(lockMethodName)) lockMethod = method;

        String error = null;
        if (lockMethod == null) error = "doesn't exist";
        else if (!lockMethod.desc.equals(
            targetNode.desc.substring(0, targetNode.desc.indexOf(')') + 1) + "Ljava/util/concurrent/locks/Lock;"))
            error = "has the wrong parameters or doesn't return a Lock";
        else if (Bytecode.isStatic(lockMethod) != Bytecode.isStatic(targetNode))
            error = "has to be static if (and only if) the other method is";
        else if (targetNode.instructions.getFirst() == null) error = "can't be used on an abstract method";
        if (error != null) throw new IllegalArgumentException(
            "Lock method " + lockMethodName + " for " + targetNode.name + " in " + classNode.name + " " + error);

        int lockLocal = targetNode.maxLocals++;
        int exceptionLocal = targetNode.maxLocals++;
        LabelNode startLabel = new LabelNode();
        LabelNode handlerLabel = new LabelNode();

        InsnList before = new InsnList();
        int argument = 0;
        if (!Bytecode.isStatic(targetNode)) before.add(new VarInsnNode(Opcodes.ALOAD, argument++));
        for (Type type : Type.getArgumentTypes(targetNode.desc)) {
            before.add(new VarInsnNode(type.getOpcode(Opcodes.ILOAD), argument));
            argument += type.getSize();
        }
        int opcode = Bytecode.isStatic(lockMethod) ? Opcodes.INVOKESTATIC
            : (lockMethod.access & Opcodes.ACC_PRIVATE) != 0 ? Opcodes.INVOKESPECIAL : Opcodes.INVOKEVIRTUAL;
        before.add(new MethodInsnNode(opcode, classNode.name, lockMethod.name, lockMethod.desc, false));
        before.add(new VarInsnNode(Opcodes.ASTORE, lockLocal));
        before.add(startLabel);

        for (AbstractInsnNode node : targetNode.instructions.toArray()) {
            if (node.getOpcode() >= Opcodes.IRETURN && node.getOpcode() <= Opcodes.RETURN)
                targetNode.instructions.insertBefore(node, createUnlock(lockLocal));
        }

        InsnList after = new InsnList();
        after.add(handlerLabel);
        after.add(new VarInsnNode(Opcodes.ASTORE, exceptionLocal));
        after.add(createUnlock(lockLocal));
        after.add(new VarInsnNode(Opcodes.ALOAD, exceptionLocal));
        after.add(new InsnNode(Opcodes.ATHROW));

        targetNode.instructions.insertBefore(targetNode.instructions.getFirst(), before);
        targetNode.instructions.add(after);
        // The last one, so exceptions which the method catches itself don't end up here.
        targetNode.tryCatchBlocks.add(new TryCatchBlockNode(startLabel, handlerLabel, handlerLabel, null));
        targetNode.maxStack = Math.max(targetNode.maxStack + 1, argument);
    }

    /** The return value can stay on the stack during this. */
    private static InsnList createUnlock(int lockLocal) {
        InsnList list = new InsnList();
        LabelNode skipLabel = new LabelNode();
        list.add(new VarInsnNode(Opcodes.ALOAD, lockLocal));
        list.add(new JumpInsnNode(Opcodes.IFNULL, skipLabel));
        list.add(new VarInsnNode(Opcodes.ALOAD, lockLocal));
        list.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, "java/util/concurrent/locks/Lock", "unlock", "()V", true));
        list.add(skipLabel);
        return list;
    }

    private static boolean isFieldStatic(String ownerClass, String fieldName) {
        try {
            ClassReader reader = new ClassReader(ownerClass);
            ClassNode cn = new ClassNode();
            reader.accept(cn, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            for (FieldNode fieldNode : cn.fields) {
                if (fieldNode.name.equals(fieldName)) return Bytecode.isStatic(fieldNode);
            }
            throw new IllegalStateException("Field not found: " + fieldName);
        } catch (IOException e) {
            throw new RuntimeException("Could not read class: " + ownerClass, e);
        }
    }

    private static void injectSynchronization(ClassNode classNode, MethodNode targetNode, String fieldDescriptor) {

        if (fieldDescriptor.equals("this")) {
            // lets see if this funk works,,,
            targetNode.access |= Opcodes.ACC_SYNCHRONIZED;
            return;
        }

        InsnList before = new InsnList();
        InsnList after = new InsnList();

        // Labels for the synchronized block
        LabelNode startLabel = new LabelNode();
        LabelNode monitorEnterLabel = new LabelNode();
        LabelNode monitorEndLabel = new LabelNode();
        LabelNode handlerLabel = new LabelNode();
        LabelNode afterEndLabel = new LabelNode();

        // Allocate local variables for the monitor object and exception
        int monitorLocal = targetNode.maxLocals;
        targetNode.maxLocals++;
        int exceptionLocal = targetNode.maxLocals;
        targetNode.maxLocals++;

        // Parse field descriptor: "Lowner/class;fieldName:Lfield/type;"
        int firstSemicolon = fieldDescriptor.indexOf(';');
        if (firstSemicolon == -1) {
            return; // Invalid format
        }

        String ownerClass = fieldDescriptor.substring(1, firstSemicolon); // Remove leading 'L'
        String srgOwnerClass = ownerClass;
        // we have to reobfuscate this :fear:
        if (SpoolCoreMod.isObfuscatedEnv) {
            SpoolLogger.logger.debug("Pre-reobfuscation class - " + ownerClass);
            String obfName = ObfuscatedClassHandler.classSRGToObf(ownerClass);
            ownerClass = obfName == null ? ownerClass : obfName;
        }
        SpoolLogger.logger.debug("Owner class - " + ownerClass);

        String remainder = fieldDescriptor.substring(firstSemicolon + 1);
        int colon = remainder.indexOf(':');
        if (colon == -1) {
            return; // Invalid format
        }

        String fieldName = remainder.substring(0, colon);
        String staticCheckFieldName = fieldName;
        String fieldType = remainder.substring(colon + 1);
        if (SpoolCoreMod.isObfuscatedEnv) {
            SpoolLogger.logger.debug("Pre-reobfuscation field name - " + fieldName);
            // String obfName = ObfuscatedClassHandler.classSRGToObf(fieldType);
            // fieldType = obfName == null ? fieldType : obfName;

            // integrate this into gammalib eventually lmao
            MappingFieldSrg obfName = ObfuscatedClassHandler.fieldMCPToSRG(srgOwnerClass, fieldName);
            fieldName = obfName == null ? fieldName : obfName.getSimpleName();

            obfName = ObfuscatedClassHandler.fieldMCPToObf(srgOwnerClass, fieldName);
            staticCheckFieldName = obfName == null ? staticCheckFieldName : obfName.getSimpleName();
        }
        SpoolLogger.logger.debug("Field name - " + fieldName);
        SpoolLogger.logger.debug("Static check field name - " + staticCheckFieldName);

        // Non-static fields only work on the current class, static fields work with any owner class.
        before.add(startLabel);

        if (isFieldStatic(ownerClass, staticCheckFieldName)) {
            SpoolLogger.logger.debug("Injecting as static field");
            // get static field
            before.add(new FieldInsnNode(Opcodes.GETSTATIC, srgOwnerClass, fieldName, fieldType));
        } else {
            SpoolLogger.logger.debug("Injecting as non-static field");
            before.add(new VarInsnNode(Opcodes.ALOAD, 0)); // get this
            // get field on this
            before.add(new FieldInsnNode(Opcodes.GETFIELD, srgOwnerClass, fieldName, fieldType));
        }

        before.add(new InsnNode(Opcodes.DUP));
        before.add(new VarInsnNode(Opcodes.ASTORE, monitorLocal)); // store monitor object
        // before.add(new VarInsnNode(Opcodes.ALOAD, monitorLocal)); // load monitor object
        before.add(new InsnNode(Opcodes.MONITORENTER)); // enter monitor
        before.add(monitorEnterLabel);

        // Exception handler
        after.add(monitorEndLabel);
        after.add(new JumpInsnNode(Opcodes.GOTO, afterEndLabel));
        after.add(handlerLabel);
        after.add(new VarInsnNode(Opcodes.ASTORE, exceptionLocal));
        after.add(new VarInsnNode(Opcodes.ALOAD, monitorLocal));
        after.add(new InsnNode(Opcodes.MONITOREXIT));
        after.add(new VarInsnNode(Opcodes.ALOAD, exceptionLocal));
        after.add(new InsnNode(Opcodes.ATHROW));
        after.add(afterEndLabel);

        // Add try-catch block
        TryCatchBlockNode tryCatch = new TryCatchBlockNode(monitorEnterLabel, monitorEndLabel, handlerLabel, null);
        targetNode.tryCatchBlocks.add(tryCatch);

        // Add local variable annotations for debugging
        if (targetNode.localVariables == null) {
            targetNode.localVariables = new ObjectArrayList<>();
        }
        targetNode.localVariables
            .add(new LocalVariableNode("spool$sync$monitor", fieldType, null, startLabel, afterEndLabel, monitorLocal));
        targetNode.localVariables.add(
            new LocalVariableNode(
                "spool$sync$exception",
                "Ljava/lang/Throwable;",
                null,
                handlerLabel,
                afterEndLabel,
                exceptionLocal));

        // Set the method instructions
        AbstractInsnNode node = targetNode.instructions.getFirst();
        if (node == null) throw new IllegalArgumentException(
            "Method " + targetNode.name + " in " + classNode.name + " has no instructions (abstract)!");
        targetNode.instructions.insertBefore(node, before);
        targetNode.instructions.forEach((insnNode) -> {
            if (insnNode.getOpcode() == Opcodes.RETURN || insnNode.getOpcode() == Opcodes.ARETURN
                || insnNode.getOpcode() == Opcodes.IRETURN
                || insnNode.getOpcode() == Opcodes.FRETURN
                || insnNode.getOpcode() == Opcodes.DRETURN
                || insnNode.getOpcode() == Opcodes.LRETURN) {
                InsnList exit = new InsnList();
                exit.add(new VarInsnNode(Opcodes.ALOAD, monitorLocal));
                exit.add(new InsnNode(Opcodes.MONITOREXIT));
                targetNode.instructions.insertBefore(insnNode, exit);
            }
        });
        targetNode.instructions.add(after);

        targetNode.maxStack += 3;
    }
}
