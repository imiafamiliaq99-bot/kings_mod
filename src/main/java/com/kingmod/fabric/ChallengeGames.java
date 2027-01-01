package com.kingmod.fabric;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.particles.ParticleTypes;

/**
 * Серверная логика королевских состязаний.
 * Координаты досок: a1-h8. Шахматы поддерживают рокировку и взятие на проходе.
 */
final class ChallengeGames {
    enum Result { NONE, KING, CHALLENGER, DRAW }
    private static final class Question {
        final String text, answer;
        final List<String> options;
        Question(String text, String answer, String... options) {
            this.text=text; this.answer=answer; this.options=List.of(options);
        }
    }
    private static final List<Question> QUESTIONS = List.of(
        new Question("Какая планета Солнечной системы самая большая?", "юпитер", "Марс", "Юпитер", "Сатурн", "Земля"),
        new Question("Сколько сторон у шестиугольника?", "6", "5", "6", "7", "8"),
        new Question("Какой химический символ у золота?", "au", "Ag", "Au", "Fe", "O"),
        new Question("Кто написал роман «Евгений Онегин»?", "пушкин", "Лермонтов", "Гоголь", "Пушкин", "Толстой"),
        new Question("Чему равен квадратный корень из 144?", "12", "10", "11", "12", "14"),
        new Question("Как называется процесс превращения жидкости в газ?", "испарение", "плавление", "испарение", "конденсация", "кристаллизация"),
        new Question("Сколько минут в двух часах?", "120", "60", "100", "120", "180"),
        new Question("Какой океан самый большой?", "тихий", "Атлантический", "Индийский", "Северный Ледовитый", "Тихий"),
        new Question("Как называется ближайшая к Земле звезда?", "солнце", "Сириус", "Проксима Центавра", "Солнце", "Вега"),
        new Question("Сколько будет 7 × 8?", "56", "48", "54", "56", "64"),
        new Question("В каком году закончилась Вторая мировая война?", "1945", "1939", "1941", "1945", "1950"),
        new Question("Как называется наука о грибах?", "микология", "ботаника", "микология", "зоология", "экология")
    );

    private final KingChallenges.Game game;
    private final UUID challenger, king;
    private final Random random = new Random();
    private final List<Question> quizDeck = new ArrayList<>(QUESTIONS);
    private UUID turn;
    private final char[][] board = new char[8][8];
    private final int[] ping = new int[2];
    private final Map<UUID,String> pingVotes = new HashMap<>();
    private double pingT = 0.5, pingSpeed = 0.025;
    private int pingDirection = -1, pingWaitingPlayer = -1, pingServeWait;
    private long pingDeadline;
    private int chessCastleRights = 15, chessEpX = -1, chessEpY = -1;
    private int quizRound, quizChallenger, quizKing, questionIndex;
    private long questionDeadline;
    private Question question;
    private final int[] backgammon = new int[24];
    private final int[] bar = new int[2];
    private final List<Integer> dice = new ArrayList<>();
    private final int[] borneOff = new int[2];
    private int forcedX=-1, forcedY=-1;
    private boolean finished;
    private Result result = Result.NONE;
    private String lastMessage = "";

    ChallengeGames(KingChallenges.Game game, UUID challenger, UUID king, long now) {
        this.game=game; this.challenger=challenger; this.king=king; this.turn=challenger;
        if (game == KingChallenges.Game.CHESS) initChess();
        if (game == KingChallenges.Game.CHECKERS) initCheckers();
        if (game == KingChallenges.Game.BACKGAMMON) initBackgammon();
        if (game == KingChallenges.Game.QUIZ) { Collections.shuffle(quizDeck, random); nextQuestion(now); }
    }

    private void initChess() {
        String[] rows={"rnbqkbnr","pppppppp","........","........","........","........","PPPPPPPP","RNBQKBNR"};
        for(int y=0;y<8;y++) for(int x=0;x<8;x++) board[y][x]=rows[7-y].charAt(x);
        turn=challenger;
    }
    private void initCheckers() {
        for(int y=0;y<8;y++) for(int x=0;x<8;x++) board[y][x]='.';
        for(int y=0;y<3;y++) for(int x=0;x<8;x++) if((x+y)%2==1) board[y][x]='w';
        for(int y=5;y<8;y++) for(int x=0;x<8;x++) if((x+y)%2==1) board[y][x]='b';
        turn=challenger;
    }
    private void initBackgammon() {
        backgammon[0]=2; backgammon[11]=5; backgammon[16]=3; backgammon[18]=5;
        backgammon[23]=-2; backgammon[12]=-5; backgammon[7]=-3; backgammon[5]=-5; turn=challenger;
    }
    boolean isFinished(){ return finished; }
    Result result(){ return result; }
    String status(long gameTime) {
        if(finished) return "Состязание завершено: "+result;
        return switch(game) {
            case CHESS, CHECKERS -> boardText();
            case BACKGAMMON -> "Нарды: "+pointsText()+"\nСнято: претендент "+borneOff[0]+"/15, король "+borneOff[1]+"/15. Ход: "+name(turn)+". /king match roll, затем /king match move <от 1-24> <на 1-24|off>.";
            case PING_PONG -> "Пинг-понг: претендент "+ping[0]+" : "+ping[1]+" король. Мяч движется между игроками; когда он подходит к вам, отбейте его: /king match hit.";
            case QUIZ -> "Викторина, раунд "+quizRound+"/10. Счёт: претендент "+quizChallenger+" : "+quizKing+" король. Вопрос: "+(question==null?"—":question.text)+" Варианты: "+(question==null?"":String.join(" / ",question.options));
        };
    }
    private String boardText() {
        StringBuilder s=new StringBuilder(game==KingChallenges.Game.CHESS?"Шахматы (претендент — белые, король — чёрные):\n":"Шашки (претендент — белые, король — чёрные):\n");
        for(int y=7;y>=0;y--){s.append(y+1).append(" ");for(int x=0;x<8;x++)s.append(board[y][x]).append(' ');s.append('\n');}
        s.append("  a b c d e f g h\nХод: ").append(name(turn)).append(". Ход: /king match move <от> <на>.");
        return s.toString();
    }
    private String pointsText(){StringBuilder s=new StringBuilder();for(int i=23;i>=0;i--)if(backgammon[i]!=0)s.append(i+1).append(':').append(backgammon[i]).append(' ');return s.append("| bar ").append(bar[0]).append(':').append(bar[1]).toString();}
    private String name(UUID id){return id.equals(challenger)?"претендент":"король";}

    String move(ServerPlayer player, String from, String to) {
        if(!participant(player)) return "Вы не участник состязания.";
        if(!turn.equals(player.getUUID())) return "Сейчас ходит "+name(turn)+".";
        if(game==KingChallenges.Game.CHESS) return chessMove(from,to);
        if(game==KingChallenges.Game.CHECKERS) return checkersMove(from,to);
        if(game==KingChallenges.Game.BACKGAMMON) return backgammonMove(player,from,to);
        return "В этой игре команда move не используется.";
    }
    private String chessMove(String from,String to) {
        int[] a=square(from), b=square(to); if(a==null||b==null)return "Укажите клетки, например e2 e4.";
        int x=a[0],y=a[1],X=b[0],Y=b[1];
        char p=board[y][x], target=board[Y][X];
        boolean white=Character.isUpperCase(p);
        if(p=='.'||white!=turn.equals(challenger))return "На исходной клетке нет вашей фигуры.";
        if(target!='.'&&Character.isUpperCase(target)==white)return "Нельзя бить свою фигуру.";
        if(Character.toLowerCase(target)=='k')return "Короля нельзя брать: поставьте мат.";
        if(!chessShape(p,x,y,X,Y))return "Недопустимый ход фигуры или путь перекрыт.";
        char[][] backup=copyBoard(); int oldRights=chessCastleRights, oldEpX=chessEpX, oldEpY=chessEpY;
        boolean pawn=Character.toLowerCase(p)=='p', castle=Character.toLowerCase(p)=='k'&&Math.abs(X-x)==2;
        boolean enPassant=pawn&&x!=X&&target=='.';
        board[y][x]='.';
        if(enPassant) board[Y-(white?1:-1)][X]='.';
        board[Y][X]=p;
        if(castle) {
            if(X==6){board[Y][5]=board[Y][7];board[Y][7]='.';}
            else {board[Y][3]=board[Y][0];board[Y][0]='.';}
        }
        updateCastleRights(p,x,y,target,X,Y);
        chessEpX=-1; chessEpY=-1;
        if(pawn&&Math.abs(Y-y)==2){chessEpX=x;chessEpY=(y+Y)/2;}
        if(pawn&&(Y==7||Y==0))board[Y][X]=white?'Q':'q';
        if(inCheck(white)) {
            restoreBoard(backup);chessCastleRights=oldRights;chessEpX=oldEpX;chessEpY=oldEpY;
            return "Такой ход оставляет вашего короля под шахом.";
        }
        if(!hasLegalChessMove(!white)) {
            if(inCheck(!white)){finished=true;result=white?Result.CHALLENGER:Result.KING;return "Мат! Победил "+name(white?challenger:king)+".";}
            finished=true;result=Result.DRAW;return "Пат! Ничья.";
        }
        turn=turn.equals(challenger)?king:challenger;
        return "Ход принят. "+(inCheck(!white)?"Шах! ":"")+(castle?"Рокировка. ":enPassant?"Взятие на проходе. ":"")+boardText();
    }
    private char[][] copyBoard(){char[][] b=new char[8][];for(int y=0;y<8;y++)b[y]=board[y].clone();return b;}
    private void restoreBoard(char[][] b){for(int y=0;y<8;y++)System.arraycopy(b[y],0,board[y],0,8);}
    private void updateCastleRights(char p,int x,int y,char captured,int X,int Y){
        if(p=='K')chessCastleRights&=~3;if(p=='k')chessCastleRights&=~12;
        if(p=='R'&&y==0&&x==7)chessCastleRights&=~1;
        if(p=='R'&&y==0&&x==0)chessCastleRights&=~2;
        if(p=='r'&&y==7&&x==7)chessCastleRights&=~4;
        if(p=='r'&&y==7&&x==0)chessCastleRights&=~8;
        if(captured=='R'&&Y==0&&X==7)chessCastleRights&=~1;
        if(captured=='R'&&Y==0&&X==0)chessCastleRights&=~2;
        if(captured=='r'&&Y==7&&X==7)chessCastleRights&=~4;
        if(captured=='r'&&Y==7&&X==0)chessCastleRights&=~8;
    }
    private boolean canCastle(boolean white,boolean kingSide){
        int y=white?0:7, bit=white?(kingSide?1:2):(kingSide?4:8);
        char k=white?'K':'k',r=white?'R':'r';
        int rx=kingSide?7:0;
        if((chessCastleRights&bit)==0||board[y][4]!=k||board[y][rx]!=r||inCheck(white))return false;
        int[] empty=kingSide?new int[]{5,6}:new int[]{1,2,3};
        for(int x:empty)if(board[y][x]!='.')return false;
        char[][] backup=copyBoard();
        int transit=kingSide?5:3,dest=kingSide?6:2;
        board[y][4]='.';board[y][transit]=k;
        boolean transitSafe=!inCheck(white);
        board[y][transit]='.';board[y][dest]=k;
        boolean destinationSafe=!inCheck(white);
        restoreBoard(backup);
        return transitSafe&&destinationSafe;
    }
    private boolean chessShape(char p,int x,int y,int X,int Y){
        int dx=X-x,dy=Y-y,ax=Math.abs(dx),ay=Math.abs(dy); char q=Character.toLowerCase(p);boolean white=Character.isUpperCase(p);int dir=white?1:-1;
        if(q=='p'){
            if(dx==0&&board[Y][X]=='.'&&dy==dir)return true;
            if(dx==0&&board[Y][X]=='.'&&dy==2*dir&&y==(white?1:6)&&board[y+dir][x]=='.')return true;
            if(ax==1&&dy==dir){if(board[Y][X]!='.'&&Character.isUpperCase(board[Y][X])!=white)return true;return X==chessEpX&&Y==chessEpY&&board[Y-dir][X]==(white?'p':'P');}
            return false;
        }
        if(q=='n')return ax*ay==2;
        if(q=='k'){if(ay==0&&ax==2)return x==4&&y==(white?0:7)&&canCastle(white,dx>0);return Math.max(ax,ay)==1;}
        if(q=='r'&&dx!=0&&dy!=0)return false;if(q=='b'&&ax!=ay)return false;if(q=='q'&&!(dx==0||dy==0||ax==ay))return false;
        if(q=='r'||q=='b'||q=='q'){int sx=Integer.signum(dx),sy=Integer.signum(dy);int cx=x+sx,cy=y+sy;while(cx!=X||cy!=Y){if(board[cy][cx]!='.')return false;cx+=sx;cy+=sy;}return true;}
        return false;
    }
    private boolean inCheck(boolean white){
        int kx=-1,ky=-1;char kingChar=white?'K':'k';
        for(int y=0;y<8;y++)for(int x=0;x<8;x++)if(board[y][x]==kingChar){kx=x;ky=y;}
        if(kx<0)return true;
        for(int y=0;y<8;y++)for(int x=0;x<8;x++){char p=board[y][x];if(p=='.'||Character.isUpperCase(p)==white)continue;if(attacks(p,x,y,kx,ky))return true;}
        return false;
    }
    private boolean attacks(char p,int x,int y,int X,int Y){
        int dx=X-x,dy=Y-y,ax=Math.abs(dx),ay=Math.abs(dy);char q=Character.toLowerCase(p);
        if(q=='p')return ax==1&&dy==(Character.isUpperCase(p)?1:-1);
        if(q=='n')return ax*ay==2;if(q=='k')return Math.max(ax,ay)==1;
        if(q=='r'&&dx!=0&&dy!=0)return false;if(q=='b'&&ax!=ay)return false;if(q=='q'&&!(dx==0||dy==0||ax==ay))return false;
        if(q!='r'&&q!='b'&&q!='q')return false;
        int sx=Integer.signum(dx),sy=Integer.signum(dy);for(int cx=x+sx,cy=y+sy;cx!=X||cy!=Y;cx+=sx,cy+=sy)if(board[cy][cx]!='.')return false;return true;
    }
    private boolean hasLegalChessMove(boolean white){
        for(int y=0;y<8;y++)for(int x=0;x<8;x++){char p=board[y][x];if(p=='.'||Character.isUpperCase(p)!=white)continue;
            for(int Y=0;Y<8;Y++)for(int X=0;X<8;X++){
                char t=board[Y][X];if(t!='.'&&Character.isUpperCase(t)==white)continue;
                if(Character.toLowerCase(t)=='k'||!chessShape(p,x,y,X,Y))continue;
                char[][] backup=copyBoard();boolean ep=Character.toLowerCase(p)=='p'&&x!=X&&t=='.'&&X==chessEpX&&Y==chessEpY;
                board[y][x]='.';if(ep)board[Y-(white?1:-1)][X]='.';
                board[Y][X]=p;
                if(Character.toLowerCase(p)=='k'&&Math.abs(X-x)==2){if(X==6){board[Y][5]=board[Y][7];board[Y][7]='.';}else{board[Y][3]=board[Y][0];board[Y][0]='.';}}
                boolean safe=!inCheck(white);restoreBoard(backup);if(safe)return true;
            }
        }return false;
    }
    private String checkersMove(String from,String to){
        int[] a=square(from),b=square(to);if(a==null||b==null)return "Укажите клетки, например b6 c5.";
        char p=board[a[1]][a[0]];boolean white=turn.equals(challenger);
        if(forcedX>=0&&(a[0]!=forcedX||a[1]!=forcedY))return "Продолжите серию взятий той же шашкой с "+(char)('a'+forcedX)+(forcedY+1)+".";
        if(!ownChecker(p,white))return "На исходной клетке нет вашей шашки.";
        if(board[b[1]][b[0]]!='.'||((b[0]+b[1])%2==0))return "Клетка назначения занята или светлая.";
        int dx=b[0]-a[0],dy=b[1]-a[1],dir=white?1:-1;boolean crowned=Character.isUpperCase(p);
        boolean capture=false;int capturedX=-1,capturedY=-1;
        if(crowned){
            if(Math.abs(dx)!=Math.abs(dy)||dx==0)return "Дамка ходит по диагонали.";
            int sx=Integer.signum(dx),sy=Integer.signum(dy),seen=0;
            for(int x=a[0]+sx,y=a[1]+sy;x!=b[0]&&y!=b[1];x+=sx,y+=sy){
                char mid=board[y][x];if(mid=='.')continue;
                if(ownChecker(mid,white)||++seen>1)return "На диагонали есть препятствие.";
                capturedX=x;capturedY=y;
            }
            capture=seen==1;
        } else if(Math.abs(dx)==2&&Math.abs(dy)==2){
            char mid=board[a[1]+dy/2][a[0]+dx/2];
            if(!ownChecker(mid,!white))return "На пути нет шашки соперника.";
            capture=true;capturedX=a[0]+dx/2;capturedY=a[1]+dy/2;
        } else if(Math.abs(dx)!=1||Math.abs(dy)!=1||Integer.signum(dy)!=dir)return "Обычная шашка ходит на одну клетку вперёд по диагонали.";
        if(hasCapture(white)&&!capture)return "Взятие обязательно.";
        board[b[1]][b[0]]=p;board[a[1]][a[0]]='.';if(capture)board[capturedY][capturedX]='.';
        if((white&&b[1]==7)||(!white&&b[1]==0))board[b[1]][b[0]]=white?'W':'B';
        if(capture&&hasCaptureFrom(b[0],b[1],white)){forcedX=b[0];forcedY=b[1];return "Продолжите серию взятий с "+to+".";}
        forcedX=-1;forcedY=-1;
        if(!hasAnyCheckers(!white)||!hasAnyMove(!white)){finished=true;result=white?Result.CHALLENGER:Result.KING;return "Победа: соперник не может продолжить игру.";}
        turn=white?king:challenger;return boardText();
    }
    private boolean hasCapture(boolean white){for(int y=0;y<8;y++)for(int x=0;x<8;x++)if(ownChecker(board[y][x],white)&&hasCaptureFrom(x,y,white))return true;return false;}
    private boolean hasCaptureFrom(int x,int y,boolean white){
        char p=board[y][x];if(!ownChecker(p,white))return false;
        for(int dx:new int[]{-1,1})for(int dy:new int[]{-1,1}){
            if(Character.isUpperCase(p)){
                boolean foundEnemy=false;
                for(int X=x+dx,Y=y+dy;inside(X,Y);X+=dx,Y+=dy){
                    char q=board[Y][X];if(q=='.'){if(foundEnemy)return true;continue;}
                    if(ownChecker(q,white)||foundEnemy)break;foundEnemy=true;
                }
            } else {
                int X=x+2*dx,Y=y+2*dy,mx=x+dx,my=y+dy;
                if(inside(X,Y)&&board[Y][X]=='.'&&ownChecker(board[my][mx],!white))return true;
            }
        }
        return false;
    }
    private boolean ownChecker(char p,boolean white){return white?(p=='w'||p=='W'):(p=='b'||p=='B');}
    private boolean hasAnyCheckers(boolean white){for(char[] row:board)for(char p:row)if(ownChecker(p,white))return true;return false;}
    private boolean hasAnyMove(boolean white){for(int y=0;y<8;y++)for(int x=0;x<8;x++)if(ownChecker(board[y][x],white)){if(hasCaptureFrom(x,y,white))return true;int dir=white?1:-1;for(int dx:new int[]{-1,1})for(int dy:new int[]{-1,1})if(inside(x+dx,y+dy)&&board[y+dy][x+dx]=='.'&&(Character.isUpperCase(board[y][x])||Integer.signum(dy)==dir))return true;}return false;}
    private static boolean inside(int x,int y){return x>=0&&x<8&&y>=0&&y<8;}
    private static int[] square(String s){if(s==null||s.length()!=2)return null;int x=Character.toLowerCase(s.charAt(0))-'a',y=s.charAt(1)-'1';return inside(x,y)?new int[]{x,y}:null;}

    String roll(ServerPlayer player){
        if(game!=KingChallenges.Game.BACKGAMMON)return "Бросок кубиков доступен только в нардах.";
        if(!participant(player)||!turn.equals(player.getUUID()))return "Сейчас не ваш ход.";
        if(!dice.isEmpty())return "Сначала используйте выпавшие значения.";
        int a=random.nextInt(6)+1,b=random.nextInt(6)+1;for(int i=0;i<(a==b?4:2);i++)dice.add(i<2?a:b);
        return "Выпало "+a+" и "+b+". Ваши ходы: /king match move <от 1-24> <на 1-24>. "+pointsText();
    }
    private String backgammonMove(ServerPlayer p,String from,String to){
        boolean white=p.getUUID().equals(challenger); int sign=white?1:-1; int side=white?0:1;
        int a,b; boolean fromBar=from.equalsIgnoreCase("bar");
        try { a=fromBar?-1:Integer.parseInt(from)-1; b=to.equalsIgnoreCase("off")?(white?24:-1):Integer.parseInt(to)-1; }
        catch(Exception e) { return "Используйте пункты 1-24, bar или off."; }
        if((!fromBar&&(a<0||a>23))||b< -1||b>24||dice.isEmpty())return "Сначала бросьте кубики и укажите корректные пункты.";
        boolean bearingOff=white?b==24:b==-1;
        int distance;
        if(fromBar){
            if(bar[side]<=0)return "У вас нет шашек на баре.";
            distance=white?b+1:24-b;
            if(!dice.contains(distance))return "Для входа с бара нужен соответствующий кубик. Доступны: "+dice+".";
        } else {
            if(bar[side]>0)return "Сначала верните все шашки с бара.";
            distance=bearingOff?(white?24-a:a+1):Math.abs(b-a);
            if(bearingOff){
                boolean allHome=true;
                for(int i=0;i<24;i++)if(backgammon[i]*sign>0&&(white?i<18:i>5))allHome=false;
                if(!allHome)return "Сначала соберите все шашки в своём доме.";
                if(white?a<18:a>5)return "Снимать можно только шашки из своего дома.";
            } else if((white&&b<=a)||(!white&&b>=a))return "Шашки движутся только в сторону своего дома.";
        }
        if(!dice.remove(Integer.valueOf(distance)))return "Такого значения нет среди оставшихся кубиков: "+dice+".";
        if(!fromBar&&backgammon[a]*sign<=0)return "На исходном пункте нет вашей шашки.";
        if(!bearingOff&&backgammon[b]*sign< -1)return "Нельзя встать на пункт, занятый двумя или более шашками соперника.";
        if(fromBar)bar[side]--;else backgammon[a]-=sign;
        if(bearingOff)borneOff[side]++;
        else { if(backgammon[b]==-sign){bar[1-side]++;backgammon[b]=0;} backgammon[b]+=sign; }
        if(borneOff[side]>=15){finished=true;result=white?Result.CHALLENGER:Result.KING;return "Все 15 шашек сняты. Победа "+name(p.getUUID())+"!";}
        if(dice.isEmpty()){turn=white?king:challenger;return "Ход завершён. "+status(0);}
        return "Ход принят. Остались значения кубиков "+dice+". "+pointsText();
    }
    String pass(ServerPlayer player){
        if(game!=KingChallenges.Game.BACKGAMMON)return "Пропуск хода доступен только в нардах.";
        if(!participant(player)||!turn.equals(player.getUUID()))return "Сейчас не ваш ход.";
        if(dice.isEmpty())return "Сначала бросьте кубики.";
        boolean white=player.getUUID().equals(challenger), sign=white;
        int direction=white?1:-1, side=white?0:1;
        boolean canMove=false;
        if(bar[side]>0){
            for(int die:dice){int target=white?die-1:24-die;if(target>=0&&target<24&&backgammon[target]*(white?1:-1)>=-1)canMove=true;}
        } else {
            for(int from=0;from<24;from++)if(backgammon[from]*(white?1:-1)>0){
                for(int die:dice){int to=from+direction*die;
                    if(to>=0&&to<24&&backgammon[to]*(white?1:-1)>=-1)canMove=true;
                    else if((white&&to>=24)||(!white&&to<0)){
                        boolean home=true;for(int i=0;i<24;i++)if(backgammon[i]*(white?1:-1)>0&&(white?i<18:i>5))home=false;
                        if(home&&(white?from>=18:from<=5))canMove=true;
                    }
                }
            }
        }
        if(canMove)return "У вас есть возможный ход. Используйте один из кубиков: "+dice+".";
        dice.clear();turn=white?king:challenger;return "Нет допустимых ходов. Очередь переходит сопернику. "+status(0);
    }

    String point(ServerPlayer player,String side){
        if(game!=KingChallenges.Game.PING_PONG)return "Подсчёт очков доступен только в пинг-понге.";
        if(!participant(player))return "Вы не участник.";
        String normalized=side.toLowerCase(Locale.ROOT);
        if(!normalized.equals("challenger")&&!normalized.equals("king"))return "Укажите challenger или king.";
        pingVotes.put(player.getUUID(),normalized);
        if(pingVotes.size()<2)return "Ваш результат записан. Второй участник должен подтвердить: /king match point "+normalized+".";
        String first=pingVotes.get(challenger),second=pingVotes.get(king);
        pingVotes.clear();
        if(first==null||second==null||!first.equals(second))return "Участники указали разные результаты. Голоса сброшены; повторите подтверждение.";
        int i=normalized.equals("challenger")?0:1; ping[i]++;
        if(ping[i]>=11&&ping[i]-ping[1-i]>=2){finished=true;result=i==0?Result.CHALLENGER:Result.KING;return "Матч завершён: "+ping[0]+":"+ping[1]+". Победил "+(i==0?"претендент":"король")+".";}
        return "Очко подтверждено обоими игроками. Счёт пинг-понга: "+ping[0]+":"+ping[1]+".";
    }
    String hit(ServerPlayer player){
        if(game!=KingChallenges.Game.PING_PONG)return "Отбивать мяч можно только в пинг-понге.";
        if(!participant(player))return "Вы не участник.";
        int side=player.getUUID().equals(challenger)?0:1;
        if(pingWaitingPlayer!=side)return "Сейчас мяч не у вашей стороны. Следите за снежинкой и отбивайте её, когда она приблизится.";
        pingWaitingPlayer=-1;pingDirection=side==0?1:-1;pingSpeed=Math.min(0.055,pingSpeed+0.0015);
        return "Отличный удар! Мяч летит обратно.";
    }
    private String awardPingPoint(int scorer){
        ping[scorer]++;
        if(ping[scorer]>=11&&ping[scorer]-ping[1-scorer]>=2){finished=true;result=scorer==0?Result.CHALLENGER:Result.KING;return "Матч завершён: "+ping[0]+":"+ping[1]+". Победил "+(scorer==0?"претендент":"король")+".";}
        pingT=0.5;pingDirection=-1;pingSpeed=0.025;pingWaitingPlayer=-1;pingServeWait=40;
        return "Очко "+(scorer==0?"претенденту":"королю")+". Счёт: "+ping[0]+":"+ping[1]+". Новая подача через 2 секунды.";
    }
    String answer(ServerPlayer player,String answer,long gameTime){
        if(game!=KingChallenges.Game.QUIZ)return "Ответы доступны только в викторине.";
        if(!participant(player))return "Вы не участник.";
        if(finished)return "Викторина уже завершена.";
        if(gameTime>questionDeadline){nextQuestion(gameTime);return "Время вышло. Следующий вопрос: "+question.text;}
        if(question==null)return "Вопрос не найден.";
        if(normalize(answer).equals(normalize(question.answer))){
            if(player.getUUID().equals(challenger))quizChallenger++;else quizKing++;
            quizRound++;
            if(quizRound>=10){finished=true;result=quizChallenger==quizKing?Result.DRAW:quizChallenger>quizKing?Result.CHALLENGER:Result.KING;return "Викторина завершена! "+quizChallenger+":"+quizKing+". "+resultText();}
            nextQuestion(gameTime);return "Верно! Счёт "+quizChallenger+":"+quizKing+". Следующий вопрос: "+question.text+" Варианты: "+String.join(" / ",question.options);
        }
        return "Неверно. Попробуйте ещё раз, пока не истекло время.";
    }
    private void nextQuestion(long now){
        question=quizDeck.get(questionIndex%quizDeck.size());questionIndex++;questionDeadline=now+20*20;
    }
    String tick(long now){ return tick(now,null,null); }
    String tick(long now,ServerPlayer challengerPlayer,ServerPlayer kingPlayer){
        if(game==KingChallenges.Game.PING_PONG&&!finished&&challengerPlayer!=null&&kingPlayer!=null
                &&challengerPlayer.level()==kingPlayer.level()){
            if(pingServeWait>0)pingServeWait--;
            else if(pingWaitingPlayer>=0&&now>pingDeadline){
                String msg=awardPingPoint(1-pingWaitingPlayer);if(finished)return msg;
            } else if(pingWaitingPlayer<0){
                pingT+=pingDirection*pingSpeed;
                if(pingT<=0.08){pingT=0.08;pingWaitingPlayer=0;pingDeadline=now+12;}
                else if(pingT>=0.92){pingT=0.92;pingWaitingPlayer=1;pingDeadline=now+12;}
            }
            double x=challengerPlayer.getX()+(kingPlayer.getX()-challengerPlayer.getX())*pingT;
            double y=Math.max(challengerPlayer.getY(),kingPlayer.getY())+1.25;
            double z=challengerPlayer.getZ()+(kingPlayer.getZ()-challengerPlayer.getZ())*pingT;
            challengerPlayer.level().sendParticles(ParticleTypes.SNOWFLAKE,x,y,z,2,0.015,0.015,0.015,0);
        }
        if(game==KingChallenges.Game.QUIZ&&!finished&&now>questionDeadline){
            quizRound++;if(quizRound>=10){finished=true;result=quizChallenger==quizKing?Result.DRAW:quizChallenger>quizKing?Result.CHALLENGER:Result.KING;return "Время вышло. Викторина завершена: "+quizChallenger+":"+quizKing+". "+resultText();}
            nextQuestion(now);return "Время вышло. Следующий вопрос: "+question.text+" Варианты: "+String.join(" / ",question.options);
        }return "";
    }
    private String resultText(){return result==Result.CHALLENGER?"Победил претендент.":result==Result.KING?"Победил король.":"Ничья.";}
    private boolean participant(ServerPlayer p){return p.getUUID().equals(challenger)||p.getUUID().equals(king);}
    private static String normalize(String s){return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]","");}
}
