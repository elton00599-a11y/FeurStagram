import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.Reference;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction21c;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction31c;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Replaces the extension classes compiled into an already patched APK's dex
 * files with a newer build of the extension.
 *
 * Usage: java -cp <dexlib2+guava> SwapExtension.java <dex-dir> <extension.dex> <package-prefix>
 *        [<old-app-package> <new-app-package>]
 *
 * Every class of the package is removed from the classes*.dex files in
 * dex-dir (rewritten in place), and the new extension dex is added after them
 * as the next classesN.dex. Before writing anything, every method and field of
 * the package that the app's own (patched) code calls is checked to exist in
 * the new build: a missing one would crash the app at runtime.
 *
 * With the last two arguments, the old application package name is replaced in
 * every string constant of the app (package checks, provider authorities).
 */
public class SwapExtension {
    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        DexFile extension = DexFileFactory.loadDexFile(new File(args[1]), Opcodes.getDefault());
        String prefix = "L" + args[2].replace('.', '/') + "/";

        String oldPackage = args.length > 4 ? args[3] : null;
        String newPackage = args.length > 4 ? args[4] : null;

        Set<String> provided = new HashSet<>();
        for (ClassDef c : extension.getClasses()) {
            provided.add(c.getType());
            for (Method m : c.getMethods()) provided.add(key(m));
            for (Field f : c.getFields()) provided.add(key(f));
        }

        List<File> dexes = new ArrayList<>();
        for (int i = 1; ; i++) {
            File f = new File(dir, i == 1 ? "classes.dex" : "classes" + i + ".dex");
            if (!f.isFile()) break;
            dexes.add(f);
        }
        if (dexes.isEmpty()) throw new IllegalStateException("No classes.dex in " + dir);

        Set<String> missing = new TreeSet<>();
        List<DexFile> loaded = new ArrayList<>();
        int removed = 0;
        for (File f : dexes) {
            DexFile dex = DexFileFactory.loadDexFile(f, Opcodes.getDefault());
            loaded.add(dex);
            for (ClassDef c : dex.getClasses()) {
                if (c.getType().startsWith(prefix)) {
                    removed++;
                    continue;
                }
                for (Method m : c.getMethods()) {
                    MethodImplementation impl = m.getImplementation();
                    if (impl == null) continue;
                    for (Instruction insn : impl.getInstructions()) {
                        if (!(insn instanceof ReferenceInstruction)) continue;
                        Reference ref = ((ReferenceInstruction) insn).getReference();
                        String k = null;
                        if (ref instanceof MethodReference
                                && ((MethodReference) ref).getDefiningClass().startsWith(prefix)) {
                            k = key((MethodReference) ref);
                        } else if (ref instanceof FieldReference
                                && ((FieldReference) ref).getDefiningClass().startsWith(prefix)) {
                            k = key((FieldReference) ref);
                        }
                        if (k != null && !provided.contains(k)) missing.add(k + "  (from " + c.getType() + ")");
                    }
                }
            }
        }
        if (removed == 0) throw new IllegalStateException("No " + prefix + " class in the APK: is it a patched build?");
        if (!missing.isEmpty()) {
            System.err.println("The new extension lacks what the patched app calls:");
            for (String m : missing) System.err.println("  " + m);
            System.exit(2);
        }

        for (int i = 0; i < dexes.size(); i++) {
            DexFile dex = loaded.get(i);
            boolean touched = false;
            for (ClassDef c : dex.getClasses()) {
                if (c.getType().startsWith(prefix) || usesString(c, oldPackage)) { touched = true; break; }
            }
            if (!touched) continue;
            DexPool pool = new DexPool(dex.getOpcodes());
            for (ClassDef c : dex.getClasses()) {
                if (c.getType().startsWith(prefix)) continue;
                pool.internClass(usesString(c, oldPackage) ? replaceString(c, oldPackage, newPackage) : c);
            }
            pool.writeTo(new FileDataStore(dexes.get(i)));
            System.out.println("rewrote " + dexes.get(i).getName());
        }

        File added = new File(dir, "classes" + (dexes.size() + 1) + ".dex");
        DexPool pool = new DexPool(extension.getOpcodes());
        for (ClassDef c : extension.getClasses()) pool.internClass(c);
        pool.writeTo(new FileDataStore(added));
        System.out.println("removed " + removed + " old classes, added "
                + extension.getClasses().size() + " in " + added.getName());
    }

    private static String string(Instruction insn) {
        if (insn.getOpcode() != Opcode.CONST_STRING && insn.getOpcode() != Opcode.CONST_STRING_JUMBO) return "";
        return ((StringReference) ((ReferenceInstruction) insn).getReference()).getString();
    }

    private static boolean usesString(ClassDef c, String text) {
        if (text == null) return false;
        for (Method m : c.getMethods()) {
            if (m.getImplementation() == null) continue;
            for (Instruction insn : m.getImplementation().getInstructions()) {
                if (string(insn).contains(text)) return true;
            }
        }
        return false;
    }

    /** The class with oldText replaced in its string constants. Instruction sizes stay the same. */
    private static ClassDef replaceString(ClassDef c, String oldText, String newText) {
        List<Method> methods = new ArrayList<>();
        for (Method m : c.getMethods()) {
            MethodImplementation impl = m.getImplementation();
            if (impl == null) { methods.add(m); continue; }
            List<Instruction> code = new ArrayList<>();
            for (Instruction insn : impl.getInstructions()) {
                String s = string(insn);
                if (s.contains(oldText)) {
                    int register = ((OneRegisterInstruction) insn).getRegisterA();
                    ImmutableStringReference ref = new ImmutableStringReference(s.replace(oldText, newText));
                    insn = insn.getOpcode() == Opcode.CONST_STRING
                            ? new ImmutableInstruction21c(insn.getOpcode(), register, ref)
                            : new ImmutableInstruction31c(insn.getOpcode(), register, ref);
                }
                code.add(insn);
            }
            methods.add(new ImmutableMethod(m.getDefiningClass(), m.getName(), m.getParameters(), m.getReturnType(),
                    m.getAccessFlags(), m.getAnnotations(), m.getHiddenApiRestrictions(),
                    new ImmutableMethodImplementation(impl.getRegisterCount(), code, impl.getTryBlocks(),
                            impl.getDebugItems())));
        }
        return new ImmutableClassDef(c.getType(), c.getAccessFlags(), c.getSuperclass(), c.getInterfaces(),
                c.getSourceFile(), c.getAnnotations(), c.getFields(), methods);
    }

    private static String key(MethodReference m) {
        return m.getDefiningClass() + "->" + m.getName() + "(" + String.join("", m.getParameterTypes()) + ")" + m.getReturnType();
    }

    private static String key(FieldReference f) {
        return f.getDefiningClass() + "->" + f.getName() + ":" + f.getType();
    }
}
