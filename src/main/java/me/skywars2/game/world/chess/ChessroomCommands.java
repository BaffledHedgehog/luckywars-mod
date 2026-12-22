package me.skywars2.game.world.chess;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import me.skywars2.SkyWars2;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;

/** Player controls do not expose an engine, an opponent's private state or an executable command channel. */
public final class ChessroomCommands {
    private ChessroomCommands(){}
    public static void register(LiteralArgumentBuilder<CommandSourceStack> root){
        root.then(Commands.literal("chess").executes(context->{
            var game=SkyWars2.game();if(game==null)return 0;
            context.getSource().sendSuccess(()->Component.translatable("skywars2.chessroom.command_help"),false);return 1;
        }).then(Commands.literal("resign").executes(context->act(context,"resign",null)))
          .then(Commands.literal("draw").executes(context->act(context,"draw",null)))
          .then(Commands.literal("claim").executes(context->act(context,"claim",null))
                  .then(Commands.argument("move",StringArgumentType.word()).executes(context->act(context,"claim",StringArgumentType.getString(context,"move")))))
          .then(Commands.literal("adjudicate").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                  .then(Commands.argument("player",EntityArgument.player()).executes(context->{
                      var game=SkyWars2.game();return game!=null&&game.chessroom().adjudicate(EntityArgument.getPlayer(context,"player"))?1:0;
                  }))));
    }
    private static int act(CommandContext<CommandSourceStack> context,String action,String move)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
        var game=SkyWars2.game();if(game==null)return 0;var player=context.getSource().getPlayerOrException();
        try{return (switch(action){case "resign"->game.chessroom().resign(player);case "draw"->game.chessroom().draw(player);default->game.chessroom().claimDraw(player,move);})?1:0;}
        catch(IllegalArgumentException error){context.getSource().sendFailure(Component.translatable("skywars2.chessroom.invalid_move"));return 0;}
    }
}
