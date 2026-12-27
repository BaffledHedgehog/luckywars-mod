package me.skywars2.media.client;

import java.lang.classfile.ClassFile;
import java.lang.classfile.Instruction;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.LoadInstruction;
import java.util.ArrayList;
import java.util.List;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import me.skywars2.media.client.mixin.TabSpacingMixin;

/** Check the pinned native render bytecode, rather than assuming every9 is a row height. */
public final class TabSpacingChecks {
    public static void main(String[] args)throws Exception{
        try(var in=TabSpacingChecks.class.getResourceAsStream("/net/minecraft/client/gui/components/PlayerTabOverlay.class")){
            if(in==null)throw new AssertionError("actual native client class required");
            var model=ClassFile.of().parse(in.readAllBytes());
            var method=model.methods().stream().filter(m->m.methodName().stringValue().equals("extractRenderState")).findFirst().orElseThrow();
            var code=method.code().orElseThrow().elementStream().filter(Instruction.class::isInstance).map(Instruction.class::cast).toList();
            var constants=new ArrayList<Integer>();
            for(int i=0;i<code.size();i++)if(code.get(i) instanceof ConstantInstruction c&&Integer.valueOf(9).equals(c.constantValue()))constants.add(i);
            if(constants.size()!=9)throw new AssertionError("pinned native render shape changed: "+constants.size());
            if(code.stream().filter(c->c instanceof ConstantInstruction k&&Integer.valueOf(20).equals(k.constantValue())).count()!=1)
                throw new AssertionError("one native per-column row limit");
            for(int ordinal:List.of(3,4,6)){
                int at=constants.get(ordinal),slot=ordinal==4?24:11;
                if(code.get(at+1).opcode()!=Opcode.IMUL||!(code.get(at-1) instanceof LoadInstruction load)||load.slot()!=slot)
                    throw new AssertionError("selected constant no longer scales native row count/index: "+ordinal);
            }
            var selector=TabSpacingMixin.class.getDeclaredMethod("skywars2$nameFrameRows",int.class).getAnnotation(ModifyConstant.class);
            if(selector==null||selector.require()!=3||selector.allow()!=3)throw new AssertionError("all3native stride sites required");
            var ordinals=java.util.Arrays.stream(selector.constant()).map(c->c.ordinal()).toList();
            if(!ordinals.equals(List.of(3,4,6)))throw new AssertionError("icons/header/footer text must keep native height");
            var columns=TabSpacingMixin.class.getDeclaredMethod("skywars2$fitTabRows",int.class).getAnnotation(ModifyConstant.class);
            if(columns==null||columns.require()!=1||columns.allow()!=1||columns.constant()[0].intValue()!=20)throw new AssertionError("native column limit site");
            for(int height:new int[]{180,240,270,360,540,720}){
                int rows=ClientTabSpacing.fitRows(20,height);
                if(rows<1||rows>20||rows*18+64>height)throw new AssertionError("spacing overflows scaled native GUI: "+height);
            }
        }
        System.out.println("PASS nativeTAB26.3: exact3 row stride/background/footer sites; nine native9constants distinguished from icons and text; strict mixin injection count");
    }
}
