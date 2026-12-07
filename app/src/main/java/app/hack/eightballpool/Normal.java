package app.hack.eightballpool;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import androidx.annotation.NonNull;

/** Manual live shot planner. Drag cue/target markers and power slider. */
public class Normal extends View {
    private final Paint white = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint targetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint guidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint objectPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ghostPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stopPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float cueX, cueY, targetX, targetY;
    private float power = .55f;
    private float downX, downY;
    private int dragMode = 0; // 1 cue, 2 target, 3 power
    private boolean initialized;
    private final float ballR = 17f;
    private final float[][] extraBalls = new float[14][2];

    public Normal(Context c) { super(c); init(); }
    public Normal(Context c, AttributeSet a) { super(c,a); init(); }
    public Normal(Context c, AttributeSet a, int d) { super(c,a,d); init(); }

    private void init() {
        white.setColor(Color.WHITE); white.setStyle(Paint.Style.STROKE); white.setStrokeWidth(3f);
        cuePaint.setColor(Color.WHITE); cuePaint.setStyle(Paint.Style.FILL);
        targetPaint.setColor(Color.rgb(235,75,75)); targetPaint.setStyle(Paint.Style.FILL);
        guidePaint.setColor(Color.rgb(255,195,55)); guidePaint.setStrokeWidth(4f); guidePaint.setStyle(Paint.Style.STROKE);
        objectPaint.setColor(Color.rgb(50,220,170)); objectPaint.setStrokeWidth(5f); objectPaint.setStyle(Paint.Style.STROKE);
        ghostPaint.setColor(Color.rgb(255,195,55)); ghostPaint.setStrokeWidth(3f); ghostPaint.setStyle(Paint.Style.STROKE);
        stopPaint.setColor(Color.rgb(50,220,170)); stopPaint.setStrokeWidth(4f); stopPaint.setStyle(Paint.Style.STROKE);
        sliderPaint.setColor(Color.argb(160,255,255,255)); sliderPaint.setStrokeWidth(10f); sliderPaint.setStrokeCap(Paint.Cap.ROUND);
        sliderFill.setColor(Color.rgb(255,195,55)); sliderFill.setStrokeWidth(10f); sliderFill.setStrokeCap(Paint.Cap.ROUND);
        labelPaint.setColor(Color.WHITE); labelPaint.setTextSize(25f); labelPaint.setFakeBoldText(true);
        setLayerType(View.LAYER_TYPE_SOFTWARE,null);
    }

    private float clamp(float v,float lo,float hi){ return Math.max(lo,Math.min(hi,v)); }
    private void initPoints(){
        if(initialized || getWidth()==0 || getHeight()==0) return;
        cueX=getWidth()*.30f; cueY=(getHeight()-105f)*.52f;
        targetX=getWidth()*.66f; targetY=(getHeight()-105f)*.46f;
        // Fifteen-ball rack, with each ball independently draggable.
        int index=0;
        for(int row=0;row<5;row++){
            for(int col=0;col<=row;col++){
                if(index>=extraBalls.length) break;
                extraBalls[index][0]=clamp(targetX+(row+1)*ballR*1.95f,ballR,getWidth()-ballR);
                extraBalls[index][1]=clamp(targetY+(col-row*.5f)*ballR*2.05f,ballR,getHeight()-125f);
                index++;
            }
        }
        initialized=true;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e){
        initPoints();
        float x=e.getX(), y=e.getY(), h=getHeight(), w=getWidth();
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                downX=x; downY=y;
                if(y>h-105f) dragMode=3;
                else if(Math.hypot(x-cueX,y-cueY)<ballR*3) dragMode=1;
                else if(Math.hypot(x-targetX,y-targetY)<ballR*3) dragMode=2;
                else {
                    dragMode=2;
                    for(int i=0;i<extraBalls.length;i++){
                        if(Math.hypot(x-extraBalls[i][0],y-extraBalls[i][1])<ballR*2.5f){ dragMode=10+i; break; }
                    }
                    if(dragMode==2){ targetX=x; targetY=y; }
                }
                updateDrag(x,y,w,h); return true;
            case MotionEvent.ACTION_MOVE:
                updateDrag(x,y,w,h); invalidate(); return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragMode=0; performClick(); return true;
        }
        return true;
    }

    private void updateDrag(float x,float y,float w,float h){
        if(dragMode==3){
            float left=w*.12f,right=w*.88f;
            power=clamp((x-left)/(right-left),.03f,1f);
        } else if(dragMode==1){
            cueX=clamp(x,ballR,w-ballR); cueY=clamp(y,ballR,h-125f);
        } else if(dragMode==2){
            targetX=clamp(x,ballR,w-ballR); targetY=clamp(y,ballR,h-125f);
        } else if(dragMode>=10 && dragMode<10+extraBalls.length){
            int index=dragMode-10;
            extraBalls[index][0]=clamp(x,ballR,w-ballR);
            extraBalls[index][1]=clamp(y,ballR,h-125f);
        }
        invalidate();
    }

    @Override public boolean performClick(){ super.performClick(); return true; }

    @Override protected void onDraw(@NonNull Canvas c){
        super.onDraw(c); initPoints();
        float w=getWidth(), h=getHeight();
        if(w<=0||h<=0) return;
        float dx=targetX-cueX,dy=targetY-cueY;
        float d=(float)Math.hypot(dx,dy); if(d<1f)d=1f;
        float ux=dx/d,uy=dy/d;
        // Ghost-ball center: two ball radii behind the object ball.
        float gx=targetX-ux*ballR*2f, gy=targetY-uy*ballR*2f;

        // Aim guide and ghost contact point.
        c.drawLine(cueX,cueY,gx,gy,guidePaint);
        c.drawCircle(gx,gy,ballR,ghostPaint);
        c.drawCircle(targetX,targetY,ballR,targetPaint);
        c.drawCircle(cueX,cueY,ballR,cuePaint);
        c.drawCircle(cueX,cueY,ballR,white);
        c.drawCircle(targetX,targetY,ballR,white);

        // Colour-coded preview for all 15 object balls. Drag each ball to match
        // the table layout. Directions remain estimated, not game-state detected.
        float[][] balls = new float[15][2];
        balls[0][0]=targetX; balls[0][1]=targetY;
        for(int i=0;i<extraBalls.length;i++){
            balls[i+1][0]=extraBalls[i][0];
            balls[i+1][1]=extraBalls[i][1];
        }
        int[] ballColors = new int[] {
            Color.rgb(235,75,75), Color.rgb(245,190,35), Color.rgb(45,115,225),
            Color.rgb(120,65,180), Color.rgb(235,125,35), Color.rgb(40,170,110),
            Color.rgb(130,35,55), Color.rgb(35,35,35), Color.rgb(245,190,35),
            Color.rgb(45,115,225), Color.rgb(235,75,75), Color.rgb(120,65,180),
            Color.rgb(235,125,35), Color.rgb(40,170,110), Color.rgb(130,35,55)
        };
        for (int i=0;i<balls.length;i++) {
            float bx=clamp(balls[i][0],ballR,w-ballR);
            float by=clamp(balls[i][1],ballR,h-125f);
            float vx,vy;
            if(i==0) {
                vx=ux; vy=uy;
            } else {
                float nx=bx-targetX, ny=by-targetY;
                float nd=(float)Math.hypot(nx,ny);
                if(nd<1f) nd=1f;
                vx=nx/nd; vy=ny/nd;
            }
            float travel=(75f+power*Math.min(w,h)*.38f);
            float ex=clamp(bx+vx*travel,ballR,w-ballR);
            float ey=clamp(by+vy*travel,ballR,h-125f);
            Paint pathPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
            pathPaint.setColor(ballColors[i]);
            pathPaint.setStyle(Paint.Style.STROKE);
            pathPaint.setStrokeWidth(i==0?6f:4f);
            pathPaint.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(bx,by,ex,ey,pathPaint);
            c.drawCircle(ex,ey,9f,pathPaint);
            Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(ballColors[i]);
            fill.setStyle(Paint.Style.FILL);
            c.drawCircle(bx,by,ballR,fill);
            c.drawCircle(bx,by,ballR,white);
            labelPaint.setTextSize(19f);
            c.drawText(String.valueOf(i+1),bx-5f,by+7f,labelPaint);
        }
        labelPaint.setTextSize(25f);

        // Object-ball path to the nearest cushion in the chosen direction.
        float maxT=Float.MAX_VALUE;
        if(ux>0) maxT=Math.min(maxT,(w-ballR-targetX)/ux);
        else if(ux<0) maxT=Math.min(maxT,(ballR-targetX)/ux);
        if(uy>0) maxT=Math.min(maxT,(h-125f-ballR-targetY)/uy);
        else if(uy<0) maxT=Math.min(maxT,(ballR-targetY)/uy);
        maxT=Math.max(0,maxT);
        float objEndX=targetX+ux*maxT, objEndY=targetY+uy*maxT;
        c.drawLine(targetX,targetY,objEndX,objEndY,objectPaint);
        c.drawCircle(objEndX,objEndY,10f,objectPaint);

        // Approximate cue-ball roll after impact; power changes stop estimate immediately.
        float remain=Math.max(0f,1f-power*.72f);
        float sideX=-uy, sideY=ux;
        float cueTravel=(70f+power*Math.min(w,h)*.52f)*remain;
        float stopX=clamp(gx+sideX*cueTravel*.42f,ballR,w-ballR);
        float stopY=clamp(gy+sideY*cueTravel*.42f,ballR,h-125f);
        c.drawLine(gx,gy,stopX,stopY,objectPaint);
        c.drawCircle(stopX,stopY,20f,stopPaint);
        c.drawCircle(stopX,stopY,5f,stopPaint);

        // Power slider.
        float left=w*.12f,right=w*.88f,sy=h-42f;
        c.drawLine(left,sy,right,sy,sliderPaint);
        c.drawLine(left,sy,left+(right-left)*power,sy,sliderFill);
        c.drawCircle(left+(right-left)*power,sy,14f,ghostPaint);
        c.drawText("ERŐSSÉG  "+Math.round(power*100f)+"%",left,h-68f,labelPaint);
        c.drawText("FEHÉR",Math.max(8f,cueX-36f),Math.max(28f,cueY-27f),labelPaint);
        c.drawText("CÉL",Math.max(8f,targetX-20f),Math.max(28f,targetY-27f),labelPaint);
        c.drawText("A SZÍNES GOLYÓKAT HÚZD A HELYÜKRE",left,h-100f,labelPaint);
        c.drawText("ÜTKÖZÉSI PONT",Math.min(gx+22f,w-220f),Math.max(28f,gy-18f),labelPaint);
        c.drawText("VÁRHATÓ VÉGPONT",Math.min(stopX+22f,w-255f),Math.max(28f,stopY+28f),labelPaint);
    }

    public void setPositionCircle(float x,float y){
        initPoints();
        // Preserve the old API while setting the target handle.
        targetX=clamp(x,ballR,getWidth()-ballR);
        targetY=clamp(y,ballR,getHeight()-125f);
        invalidate();
    }
}
