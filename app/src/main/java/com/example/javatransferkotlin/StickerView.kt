package com.example.javatransferkotlin

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.animation.ValueAnimator.AnimatorUpdateListener
import android.annotation.SuppressLint
import android.app.Activity
import android.app.WallpaperManager
import android.content.Context
import android.content.res.TypedArray
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.util.AttributeSet
import android.util.DisplayMetrics
import android.util.Log
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.RelativeLayout
import androidx.annotation.IntDef
import androidx.core.content.ContextCompat
import androidx.core.view.MotionEventCompat
import com.google.firebase.crashlytics.buildtools.reloc.com.google.common.eventbus.EventBus
import java.io.File
import java.io.IOException
import java.util.Arrays
import java.util.Collections


class StickerView(context: Context?, attrs: AttributeSet?, defStyleAttr: Int) :
    RelativeLayout(context, attrs, defStyleAttr) {
    private val showBorder: Boolean
    private val bringToFrontCurrentSticker: Boolean
    private var drawSticker: Boolean = true
    private var drawLine: Boolean = true
    private var showBackground: Boolean = true
    private var showIcons: Boolean = true
    private var allowShowLineHorizon: Boolean = false
    private var allowShowLineVertical: Boolean = false
    private var mappingPoint = floatArrayOf(0f)

    @Retention(AnnotationRetention.SOURCE)
    @IntDef(
        ActionMode.NONE,
        ActionMode.DRAG,
        ActionMode.ZOOM_WITH_TWO_FINGER,
        ActionMode.ICON,
        ActionMode.CLICK
    )

    protected annotation class ActionMode {
        companion object {
            const val NONE = 0
            const val DRAG = 1
            const val ZOOM_WITH_TWO_FINGER = 2
            const val ICON = 3
            const val CLICK = 4
        }
    }

    @IntDef(flag = true, value = [FLIP_HORIZONTALLY, FLIP_VERTICALLY])
    @Retention(AnnotationRetention.SOURCE)
    annotation class Flip
    companion object {
        const val DEFAULT_MIN_CLICK_DELAY_TIME = 250
        const val FLIP_HORIZONTALLY = 1
        const val FLIP_VERTICALLY = 2
    }

    private val stickers: MutableList<Sticker> = ArrayList()
    private val icons: MutableList<BitmapStickerIcon> = ArrayList(4)


    private val borderPaint = Paint()
    private val borderPaint1 = Paint()
    private val lineUpPaint = Paint()
    private val stickerRect = RectF()
    private val sizeMatrix = Matrix()
    private val downMatrix = Matrix()
    private val moveMatrix = Matrix()

    private val bitmapPoints = FloatArray(8)
    private val bitmapPointCurve = FloatArray(8)
    private val bounds = FloatArray(8)
    private val point = FloatArray(2)
    private val tmp = FloatArray(2)
    private val currentCenterPoint = PointF()
    private var midPoint = PointF()

    private val touchSlop: Int
    private var x: Float = 0f
    private var y: Float = 0f
    private var currentIcon: BitmapStickerIcon? = null
    private var downX: Float = 0f
    private var downY: Float = 0f

    private var oldDistance = 0f
    private var oldRotation = 0f
    private var currentSticker = 0
    private var oldSticker = 0
    var rectCurve: RectF? = null
    private var marginSize = 40

    @ActionMode
    private var currentMode: Int = ActionMode.NONE;
    private var handlingSticker: Sticker? = null
    private var locked: Boolean = false
    private var disableClick: Boolean = false
    private var constrained: Boolean = false
    private var onStickerOperationListener: OnStickerOperationListener? = null

    private var lastClickTime: Long = 0
    private var minClickDelayTime: Int = DEFAULT_MIN_CLICK_DELAY_TIME;
    private var isShowLine: Boolean = false
    private var originalLeft: Float = 0f
    private var originalTop: Float = 0f

    init {
        touchSlop = ViewConfiguration.get(context!!).scaledTouchSlop
        var a: TypedArray? = null
        try {
            a = context.obtainStyledAttributes(attrs, R.styleable.StickerView)
            showIcons = a.getBoolean(R.styleable.StickerView_showIcons, false)
            showBorder = a.getBoolean(R.styleable.StickerView_showBorder, false)
            bringToFrontCurrentSticker =
                a.getBoolean(R.styleable.StickerView_bringToFrontCurrentSticker, false)
            borderPaint1.setStyle(Paint.Style.STROKE)
            borderPaint1.setStrokeWidth(6F)
            borderPaint1.setPathEffect(DashPathEffect(floatArrayOf(15f, 20f), 0f))
            borderPaint1.setAntiAlias(true)
            borderPaint1.setColor(Color.WHITE)
            lineUpPaint.setStrokeWidth(2f);
            lineUpPaint.setStyle(Paint.Style.STROKE);
            lineUpPaint.setColor(Color.parseColor("#03A9F4"));
            borderPaint.setAntiAlias(true);
            borderPaint.setColor(
                a.getColor(
                    R.styleable.StickerView_borderColor,
                    context.resources.getColor(R.color.colorBGCustomview)
                )
            );
            borderPaint.setAlpha(a.getInteger(R.styleable.StickerView_borderAlpha, 128));
            marginSize = resources.getDimensionPixelSize(R.dimen._16sdp);
            configDefaultIcons();
        } finally {
            if (a != null) {
                a.recycle()
            }


        }

    }

    //kotlin sẽ tự động sinh ra :getter,setter
    fun getStickers(): List<Sticker> {
        return stickers
    }

    fun setDrawSticker(drawSticker: Boolean) {
        this.drawSticker = drawSticker
    }

    fun isDrawSticker(): Boolean {
        return drawSticker

    }

    fun setShowIcons(showIcons: Boolean) {
        this.showIcons = showIcons
    }

    fun isShowIcons(): Boolean {
        return showIcons
    }

    fun isDrawLine(): Boolean {
        return drawLine
    }

    fun setDrawLine(drawLine: Boolean) {
        this.drawLine = drawLine
    }

    fun isShowBackground(): Boolean {
        return showBackground
    }

    fun setShowBackground(showBackground: Boolean) {
        this.showBackground = showBackground
    }

    fun configDefaultIcons() {
        try {
            var deleteIcon = BitmapStickerIcon(
                ContextCompat.getDrawable(getContext(), R.drawable.ic_close_1),
                BitmapStickerIcon.LEFT_TOP
            )
            deleteIcon.setIconEvent(DeleteIconEvent());
            var zoomIcon = BitmapStickerIcon(
                ContextCompat.getDrawable(getContext(), R.drawable.ic_transform),
                BitmapStickerIcon.RIGHT_BOTOM
            )
            zoomIcon.setIconEvent(ZoomIconEvent());
            icons.clear()
            icons.add(zoomIcon)
            icons.add(deleteIcon)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun moveToTop(sticker: Sticker) {
        if (sticker is TextSticker) {
            originalLeft = getRectFBase(bitmapPoints).left
            originalTop = getRectFBase(bitmapPoints).top
            if (handlingSticker is TextSticker && (handlingSticker as TextSticker).getCurve() !== 0) {
                val rectF = getRectFBase(bitmapPointCurve)
                val stickerWidth = rectF.width()
                val leftOffset = (width - stickerWidth) / 2
                val targetX = leftOffset - rectF.left
                val targetY = height / 3f - rectF.top
                updateAnimation(sticker, rectF, targetX, targetY)
            } else {
                val rectF = getRectFBase(bitmapPoints)
                val stickerWidth = rectF.width()
                val leftOffset = (width - stickerWidth) / 2
                val targetX = leftOffset - rectF.left
                val targetY = height / 3f - rectF.top
                updateAnimation(sticker, rectF, targetX, targetY)
            }
        }
    }

    private fun updateAnimation(sticker: Sticker, rectF: RectF, targetX: Float, targetY: Float) {
        val animator = ValueAnimator.ofFloat(0f, 1f)
        animator.addUpdateListener(object : AnimatorUpdateListener {
            private var startX = 0f
            private var startY = 0f

            override fun onAnimationUpdate(animation: ValueAnimator) {
                val animatedFraction = animation.animatedFraction
                val newX = startX + animatedFraction * (targetX - startX)
                val newY = startY + animatedFraction * (targetY - startY)
                sticker.getMatrix().postTranslate(newX - startX, newY - startY)
                startX = newX
                startY = newY
                invalidate()
            }
        })

        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                super.onAnimationEnd(animation)
            }
        })
        animator.setDuration(500)
        animator.start()
    }

    fun moveToOriginalPosition(sticker: Sticker) {
        updateAnimation(
            sticker,
            getRectFBase(bitmapPoints),
            originalLeft - getRectFBase(bitmapPoints).left,
            originalTop - getRectFBase(bitmapPoints).top
        )
    }

    fun swapLayers(oldPos: Int, newPos: Int) {
        if (stickers.size >= oldPos && stickers.size >= newPos) {
            Collections.swap(stickers, oldPos, newPos)
            invalidate()
        }
    }

    fun sendToLayer(oldPos: Int, newPos: Int) {
        if (stickers.size >= oldPos && stickers.size >= newPos) {
            var s = stickers[oldPos]
            stickers.removeAt(oldPos)
            stickers.add(newPos, s)
            invalidate()
        }
    }

    protected override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (changed) {
            stickerRect.left = l.toFloat();
            stickerRect.top = t.toFloat()
            stickerRect.right = r.toFloat();
            stickerRect.bottom = b.toFloat();
        }

    }

    protected override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (drawSticker) {
            try {
                if (!showBackground) {
                    val backgroundPaint = Paint()
                    backgroundPaint.setColor(resources.getColor(R.color.color_0000000))
                    backgroundPaint.setStyle(Paint.Style.FILL)
                    canvas.drawRect(
                        0f, 0f, width.toFloat(),
                        height.toFloat(), backgroundPaint
                    )
                }
                drawStickers(canvas)
            } catch (e: Exception) {
                e.printStackTrace()

            }
        }
    }


    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        var action: Int = MotionEventCompat.getActionMasked(event)
        if (!disableClick) {
            when (action) {
                MotionEvent.ACTION_DOWN -> {
                    if (!onTouchDown(event)) {
                        return false;
                    }
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    oldDistance = calculateDistance(event)
                    oldRotation = calculateRotation(event)
                    midPoint = calculateMidPoint(event)
                    if (handlingSticker != null && isInStickerArea(
                            handlingSticker!!,
                            event.getX(1),
                            event.getY(1)
                        ) && findCurrentIconTouched() == null
                    ) {
                        currentMode = ActionMode.ZOOM_WITH_TWO_FINGER;
                    }
                }

                MotionEvent.ACTION_MOVE -> {
                    handleCurrentMode(event);
                    invalidate();
                }

                MotionEvent.ACTION_UP -> {
                    this.allowShowLineVertical = false
                    this.allowShowLineHorizon = false
                    updatePositionSticker();
                    onTouchUp(event);

                }

                MotionEvent.ACTION_POINTER_UP -> {
                    if (currentMode == ActionMode.ZOOM_WITH_TWO_FINGER && handlingSticker != null) {
                        if (onStickerOperationListener != null) {
                            onStickerOperationListener!!.onStickerZoomFinished(handlingSticker!!);
                        }
                    }
                    currentMode = ActionMode.NONE;
                }


            }
        }
        return true

    }

    fun drawStickers(canvas: Canvas) {
        var isCurve = false
        if (handlingSticker != null && !locked && (showBorder || showIcons)) {
            getStickerPoints(handlingSticker, bitmapPoints)
        }
        for (i in 0 until stickers.size) {
            var sticker: Sticker = stickers[i]
            if (sticker != null) {
                sticker.draw(canvas)
            }
        }
        if (handlingSticker != null && !locked && (showBorder || showIcons)) {
            if (handlingSticker is TextSticker && (handlingSticker as TextSticker).getCurve() !== 0) {
                isCurve = true
            }
            val x1: Float
            val y1: Float
            val x2: Float
            val y2: Float
            val x3: Float
            val y3: Float
            val x4: Float
            val y4: Float
            if (isCurve) {
                getStickerPoints2(handlingSticker, bitmapPointCurve);
                x1 = bitmapPointCurve[0];
                y1 = bitmapPointCurve[1];
                x2 = bitmapPointCurve[2];
                y2 = bitmapPointCurve[3];
                x3 = bitmapPointCurve[4];
                y3 = bitmapPointCurve[5];
                x4 = bitmapPointCurve[6];
                y4 = bitmapPointCurve[7];
            } else {
                x1 = bitmapPoints[0];
                y1 = bitmapPoints[1];
                x2 = bitmapPoints[2];
                y2 = bitmapPoints[3];
                x3 = bitmapPoints[4];
                y3 = bitmapPoints[5];
                x4 = bitmapPoints[6];
                y4 = bitmapPoints[7];
            }
            var rotation: Float = calculateRotation(x4, y4, x3, y3);
            if (showBorder) {
                canvas.save()
                canvas.rotate(rotation, (x4 - x1) / 2 + x1, (y4 - y1) / 2 + y1)
                if (handlingSticker is TextSticker && (handlingSticker as TextSticker).getCurve() !== 0) {
                    rectCurve = getRectFBase(bitmapPointCurve)
                    drawLineText(canvas, rectCurve!!)
                } else {
                    drawLineText(canvas, getRectFBase(bitmapPoints))
                    if (handlingSticker is TextSticker) {
                    }
                }
                canvas.restore()
            }
            if (showIcons) {
                for (i in 0 until icons.size) {
                    val icon = icons[i]
                    var x = 0f
                    var y = 0f
                    when (icon.getPosition()) {
                        BitmapStickerIcon.LEFT_TOP -> {
                            x = x1
                            y = y1
                        }

                        BitmapStickerIcon.RIGHT_TOP -> {
                            x = x2
                            y = y2
                        }

                        BitmapStickerIcon.LEFT_BOTTOM -> {
                            x = x3
                            y = y3
                        }

                        BitmapStickerIcon.RIGHT_BOTOM -> {
                            x = x4
                            y = y4
                        }
                    }
                    configIconMatrix(icon, x, y, rotation)
                    icon.draw(canvas, borderPaint)
                }
            }
        }
        if (this.handlingSticker != null && !locked && this.allowShowLineHorizon && (currentMode == ActionMode.DRAG) && isShowLine) {
            canvas.drawLine(
                width.toFloat() / 2.0f,
                0f,
                width.toFloat() / 2.0f,
                width.toFloat(),
                lineUpPaint
            )
        }
        if (this.handlingSticker != null && !locked && this.allowShowLineVertical && (currentMode == ActionMode.DRAG) && isShowLine) {
            canvas.drawLine(
                0f,
                height.toFloat() / 2.0f,
                width.toFloat(),
                height.toFloat() / 2.0f,
                lineUpPaint
            )
        }
    }

    private fun drawCircle(canvas: Canvas, rectF: RectF) {
        val painCircle: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
        painCircle.setStyle(Paint.Style.FILL)
        painCircle.setColor(Color.WHITE)
        canvas.drawCircle(
            (rectF.left + rectF.right) / 2,
            rectF.top,
            resources.getDimension(R.dimen._2sdp),
            painCircle
        );
        canvas.drawCircle(
            (rectF.left + rectF.right) / 2,
            rectF.bottom,
            resources.getDimension(R.dimen._2sdp),
            painCircle
        );
        canvas.drawCircle(
            rectF.left,
            (rectF.top + rectF.bottom) / 2,
            resources.getDimension(R.dimen._2sdp),
            painCircle
        );
        canvas.drawCircle(
            rectF.right,
            (rectF.top + rectF.bottom) / 2,
            resources.getDimension(R.dimen._2sdp),
            painCircle
        );
    }

    private fun getRectFBase(coordinate: FloatArray): RectF {
        val x1 = coordinate[0]
        val y1 = coordinate[1]
        val x2 = coordinate[2]
        val y2 = coordinate[3]
        val x3 = coordinate[4]
        val y3 = coordinate[5]
        val x4 = coordinate[6]
        val y4 = coordinate[7]

        val topBound = calculateDistance(x1, y1, x2, y2) / 2
        val leftBound = calculateDistance(x1, y1, x3, y3) / 2
        val middlePointX = (x4 - x1) / 2 + x1
        val middlePointY = (y4 - y1) / 2 + y1

        stickerRect.top = middlePointY - leftBound
        stickerRect.left = middlePointX - topBound
        stickerRect.right = middlePointX + topBound
        stickerRect.bottom = middlePointY + leftBound

        //if (leftBound <= 30) {
        // stickerRect.top -= 15;
        // stickerRect.bottom += 15;
        // }
        return stickerRect
    }

    fun getStickerRect(): RectF {
        return stickerRect
    }

    fun drawLineText(canvas: Canvas, rect: RectF) {
        if (drawLine) {
            val paint: Paint = Paint();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            paint.setColor(Color.WHITE);
            canvas.drawRect(rect, paint);
            drawCircle(canvas, rect);
        }
    }

    protected fun configIconMatrix(icon: BitmapStickerIcon, x: Float, y: Float, rotation: Float) {
        icon.setX(x)
        icon.setY(y)
        icon.getMatrix().reset()
        icon.getMatrix().postRotate(rotation, icon.width / 2f, icon.getHeight() / 2f)
        icon.getMatrix().postTranslate(x - icon.width / 2f, y - icon.getHeight() / 2f)

    }


    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            downX = ev.x; downY = ev.y
        }
        return super.onInterceptTouchEvent(ev)
    }


    protected fun onTouchDown(event: MotionEvent): Boolean {
        currentMode = ActionMode.DRAG
        isShowLine = true
        downX = event.x
        downY = event.y
        midPoint = calculateMidPoint()

        oldDistance = calculateDistance(midPoint.x, midPoint.y, downX, downY)
        oldRotation = calculateRotation(midPoint.x, midPoint.y, downX, downY)

        currentIcon = findCurrentIconTouched()
        if (currentIcon != null) {
            currentMode = ActionMode.ICON
            currentIcon.onActionDown(this, event)
        } else {
            handlingSticker = findHandlingSticker()
        }
        if (handlingSticker != null) {
            onStickerOperationListener!!.onStickerTouchedDown(handlingSticker!!)
            downMatrix.set(handlingSticker.getMatrix())

            mappingPoint = floatArrayOf(handlingSticker.getMappedBound().centerX())
            // Ánh xạ tọa độ tâm x của sticker qua ma trận hiện tại. Ở đây là ma trận đã lưu trước đó
            downMatrix.mapPoints(mappingPoint)
            if (bringToFrontCurrentSticker) {
                stickers.remove(handlingSticker)
                stickers.add(handlingSticker!!)
            }
        } else {
            EventBus.getDefault().postSticky(StickerEvent(false))
        }

        stickerCheck()

        if (currentIcon == null && handlingSticker == null) {
            invalidate()
            return false
        }
        invalidate()
        return true
    }

    fun clearSelectedSticker() {
        Log.d("LAM", "clearSelectedSticker: ");
        handlingSticker = null;
    }

    fun findLastSticker(): Sticker {
        if (getStickers().size > 0) {
            handlingSticker = getStickers().get(getStickers().size - 1)
            return handlingSticker
        }
        return null
    }

    protected fun onTouchUp(event: MotionEvent) {
        isShowLine = false
        val currentTime: Long = SystemClock.uptimeMillis()
        if (currentMode == ActionMode.ICON && currentIcon != null && handlingSticker != null) {
            currentIcon.onActionUp(this, event)
        }
        if (currentMode == ActionMode.DRAG && Math.abs(event.getX() - downX) < touchSlop && Math.abs(
                event.getY() - downY
            ) < touchSlop && handlingSticker != null
        ) {
            currentMode = ActionMode.CLICK
            if (onStickerOperationListener != null) {
                onStickerOperationListener!!.onStickerClicked(handlingSticker!!)
            }
            if (currentTime - lastClickTime < minClickDelayTime) {
                if (onStickerOperationListener != null) {
                    onStickerOperationListener!!.onStickerDoubleTapped(handlingSticker!!)
                }
            }
            invalidate()
        }
        if (currentMode == ActionMode.DRAG && handlingSticker != null) {
            if (onStickerOperationListener != null) {
                onStickerOperationListener!!.onStickerDragFinished(handlingSticker!!)
                invalidate()

            }
        }
        currentMode = ActionMode.NONE
        lastClickTime = currentTime
    }

    protected fun handleCurrentMode(event: MotionEvent) {
        when (currentMode) {
            ActionMode.NONE -> {}
            ActionMode.CLICK -> {}
            ActionMode.DRAG -> {
                if (handlingSticker != null) {
                    moveMatrix.set(downMatrix)
                    moveMatrix.postTranslate(event.getX() - downX, event.getY() - downY)
                    handlingSticker?.setMatrix(moveMatrix)
                    if (constrained) {
                        contrainsSticker(handlingSticker)
                    }
                    caculateRangerLockSticker(handlingSticker!!)

                }
            }

            ActionMode.ICON -> {
                if (handlingSticker != null && currentIcon != null) {
                    currentIcon.onActionMove(this, event)
                }
            }

            ActionMode.ZOOM_WITH_TWO_FINGER -> {
                if (handlingSticker != null) {
                    var newDistance: Float = calculateDistance(event)
                    val newRotation: Float = calculateRotation(event)
                    if (newDistance <= width.toFloat() / 15f) {
                        newDistance = width.toFloat() / 15f
                        if (oldDistance <= width / 15f) {
                            oldDistance = height / 15f
                        }
                    }
                    moveMatrix.set(downMatrix)
                    moveMatrix.postScale(
                        newDistance / oldDistance,
                        newDistance / oldDistance,
                        midPoint.x,
                        midPoint.y
                    )
                    moveMatrix.postRotate(newRotation - oldRotation, midPoint.x, midPoint.y)
                    handlingSticker?.setMatrix(moveMatrix)
                }


            }

        }
    }

    fun zoomAndRotateCurrentSticker(event: MotionEvent) {
        zoomAndRotateSticker(handlingSticker, event)
    }

    fun zoomAndRotateSticker(sticker: Sticker?, event: MotionEvent) {
        if (sticker != null) {
            var newDistance: Float =
                calculateDistance(midPoint.x, midPoint.y, event.getX(), event.getY())
            val newRotation: Float =
                calculateRotation(midPoint.x, midPoint.y, event.getX(), event.getY())
            moveMatrix.set(downMatrix)
            if (newDistance <= width.toFloat() / 15f) {
                newDistance = width.toFloat() / 15f
                if (oldDistance < width / 15f) {
                    oldDistance = width / 15f
                }
            }
            moveMatrix.postScale(
                newDistance / oldDistance,
                newDistance / oldDistance,
                midPoint.x,
                midPoint.y
            )
            moveMatrix.postRotate(newRotation - oldRotation, midPoint.x, midPoint.y)
            handlingSticker?.setMatrix(moveMatrix)
        }
    }

    fun setTextSizeUp(sticker: Sticker) {
        if (sticker != null) {
            sticker.getMatrix().postScale(1f, 1.05f, x, y)
        }
    }

    fun setTextSizeDown(sticker: Sticker) {
        if (sticker != null) {
            sticker.getMatrix().postScale(1f, (100f / 105f), x, y)
        }
    }

    fun rotateSticker(sticker: Sticker?, rotate: Float, scale: Float, pointF: PointF) {
        if (sticker != null && sticker.rotate) {
            val matrix: Matrix = sticker.getMatrix()
            matrix.reset()
            matrix.postScale(
                scale,
                scale,
                sticker.getCenterPoint().x,
                sticker.getCenterPoint().y
            )
            matrix.postRotate(rotate, sticker.getCenterPoint().x, sticker.getCenterPoint().y)
            matrix.postTranslate(
                pointF.x - sticker.getWidth() / 2f,
                pointF.y - sticker.getHeight() / 2f
            )
            handlingSticker?.setMatrix(matrix)
            invalidate()
        }
    }

    protected fun constrainSticker(sticker: Sticker) {
        var moveX = 0f
        var moveY = 0f

        if (sticker is TextSticker && sticker.getCurve() !== 0) {
            sticker.getMappedCenterPointCurve(
                currentCenterPoint,
                point,
                tmp,
                (sticker as TextSticker).getTextRectCurve()
            )
        } else {
            sticker.getMappedCenterPoint(currentCenterPoint, point, tmp)
        }
        if (currentCenterPoint.x < 0) {
            moveX = -currentCenterPoint.x
        }
        if (currentCenterPoint.x > width) {
            moveX = width - currentCenterPoint.x
        }
        if (currentCenterPoint.y < 0) {
            moveY = -currentCenterPoint.y
        }
        if (currentCenterPoint.y > height) {
            moveY = height - currentCenterPoint.y
        }
        sticker.getMatrix().postTranslate(moveX, moveY)
    }

    protected fun findCurrentIconTouched(): BitmapStickerIcon? {
        for (icon in icons) {
            val x: Float = icon.getX() - downX
            val y: Float = icon.getY() - downY
            val distance_pow_2 = x * x + y * y
            val additionalRadius: Float = getResources().getDimension(R.dimen._12sdp)
            val touchRadius = icon.additionalRadius + additionalRadius
            if (distance_pow_2 <= touchRadius * touchRadius) {
                return icon
            }


        }
        return null
    }

    protected fun findHandlingSticker(): Sticker? {
        for (i in stickers.size - 1 downTo 0) {
            if (isInStickerArea(stickers[i], downX.toFloat(), downY.toFloat())) {
                oldSticker = currentSticker
                currentSticker = i
                return stickers[i]
            }
        }
        return null
    }

    protected fun isInStickerArea(sticker: Sticker, downX: Float, downY: Float): Boolean {
        tmp[0] = downX; tmp[1] = downY
        return sticker.contains(tmp);
    }


    protected fun calculateMidPoint(event: MotionEvent?): PointF {
        if (handlingSticker == null) {
            midPoint.set(0f, 0f)
            return midPoint

        }
        val x = (event!!.getX(0) + event!!.getX(1)) / 2
        val y = (event!!.getY(0) + event!!.getY(1)) / 2
        midPoint[x] = y
        return midPoint
    }

    protected fun calculateMidPoint(): PointF {
        if (handlingSticker == null) {
            midPoint.set(0f, 0f);
            return midPoint;
        }
        if (handlingSticker is TextSticker && (handlingSticker as TextSticker).getCurve() != 0) {
            handlingSticker?.getMappedCenterPointCurve(
                midPoint,
                point,
                tmp,
                (handlingSticker as TextSticker).getTextRectCurve()
            );
        } else {
            handlingSticker?.getMappedCenterPoint(midPoint, point, tmp);
        }
        return midPoint;
    }


    protected fun calculateRotation(event: MotionEvent?): Float {
        if (event == null || event.pointerCount < 2) {
            return 0f
        }
        return calculateRotation(event.getX(0), event.getY(0), event.getX(1), event.getY(1))

    }

    protected fun calculateRotation(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        var x: Double = (x1 - x2).toDouble()
        var y: Double = (y1 - y2).toDouble()
        var radians: Double = Math.atan2(y, x)
        return (Math.toDegrees(radians)).toFloat()
    }

    fun calculateDistance(event: MotionEvent?): Float {
        if (event == null || event.getPointerCount() < 2) {
            return 0f
        }
        return calculateDistance(event.getX(0), event.getY(0), event.getX(1), event.getY(1))

    }

    protected fun calculateDistance(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        var x: Double = (x1 - x2).toDouble()
        var y: Double = (y1 - y2).toDouble()

        return Math.sqrt(x * x + y * y).toFloat()
    }

    protected override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        super.onSizeChanged(w, h, oldW, oldH)
        if (onStickerOperationListener != null) {
            onStickerOperationListener!!.onSizeChange(w, h, oldW, oldH);
        }
    }

    fun setSize(w: Int, h: Int) {
        onSizeChanged(w, h, w, h)
    }

    fun gava(sticker: Sticker?) {
        if (sticker == null) {
            return
        }
        val width = width.toFloat()
        val height = height.toFloat()
        val stickerWidth: Float = sticker.getWidth()
        val stickerHeight: Float = sticker.getHeight()


        val offsetX = (width - stickerWidth) / 2
        val offsetY = (height - stickerHeight) / 2

        sizeMatrix.postTranslate(offsetX, offsetY)
        invalidate()
    }

    protected fun transformSticker(sticker: Sticker?) {
        if (sticker == null) {
            return
        }
        sizeMatrix.reset()
        val width = getWidth().toFloat()
        val height = getHeight().toFloat()
        val stickerWidth: Float = sticker.getWidth()
        val stickerHeight: Float = sticker.getHeight()
        val offsetX = (width - stickerWidth) / 2
        val offsetY = (height - stickerHeight) / 2
        sizeMatrix.postTranslate(offsetX, offsetY)

        var scaleFactor: Float = 1f
        if (width < height) {
            scaleFactor = width / stickerWidth
        } else {
            scaleFactor = height / stickerHeight
        }
        sizeMatrix.postScale(scaleFactor / 2f, scaleFactor / 2f, width / 2f, height / 2f)
        sticker.getMatrix().reset()
        sticker.setMatrix(sizeMatrix)
        invalidate()
    }

    fun flipCurrentSticker(direction: Int) {
        flip(handlingSticker, direction)
    }

    fun flip(sticker: Sticker?, @Flip direction: Int) {
        if (sticker == null) {
            sticker?.getCenterPoint(midPoint)
        }
        if ((direction and FLIP_HORIZONTALLY) > 0) {
            sticker?.getMatrix().preScale(-1f, 1f, midPoint.x, midPoint.y)
            sticker?.setFlippedHorizontally(!sticker.isFlippedHorizontally())
        }
        if ((direction and FLIP_VERTICALLY) > 0) {
            sticker?.getMatrix().preScale(1f, -1f, midPoint.x, midPoint.y)
            sticker?.setFlippedVertically(!sticker.isFlippedVertically())
        }
        if (onStickerOperationListener != null) {
            onStickerOperationListener!!.onStickerFlipped(sticker!!)
        }
        invalidate()

    }

    fun replace(stiker: Stiker?): Boolean {
        return replace(stiker, false)
    }

    fun replace(sticker: Sticker?, needStayState: Boolean): Boolean {
        if (handlingSticker != null && sticker != null) {
            var width = width.toFloat()
            var height = height.toFloat()
            if (needStayState) {
                sticker.setMatrix(handlingSticker.getMatrix())
                sticker.setFlippedVertically(handlingSticker.isFlippedVertically())
                sticker.setFlippedHorizontally(handlingSticker.isFlippedHorizontally())
            } else {
                handlingSticker.getMatrix().reset()
                var offsetX = (width - handlingSticker?.getWidth()) / 2f
                var offsetY = (height - handlingSticker?.getHeight()) / 2f
                sticker.getMatrix().postTranslate(offsetX, offsetY)
                val scaleFactor: Float
                if (width < height) {
                    scaleFactor = width / handlingSticker?.getDrawable().getIntrinsicWidth()
                } else {
                    scaleFactor = height / handlingSticker?.getDrawable().getIntrinsicWidth()
                }
                sticker.getMatrix()
                    .postScale(scaleFactor / 2f, scaleFactor / 2f, width / 2f, height / 2f);

            }
            var index = stickers.indexOf(handlingSticker)
            sticker.set(index, sticker)
            handlingSticker = sticker
            invalidate()
            return true
        } else {
            return false
        }

    }

    fun remove(sticker: Sticker?): Boolean {
        if (sticker.contains(sticker)) {
            stickers.remove(sticker)
            if (onStickerOperationListener != null) {
                onStickerOperationListener.onStickerRemoved(sticker)
            }
            if (handlingSticker == sticker) {
                handlingSticker = null
            }
            invalidate()
            return true
        } else {
            return false
        }
    }

    fun removeAllStickers() {
        stickers.clear()
        if (handlingSticker != null) {
            handlingSticker!!.release()
            handlingSticker = null
        }
        invalidate()
    }

    fun addSticker(sticker: Sticker): StickerView {
        return addSticker(sticker, Sticker.Position.CENTER)
    }


    fun addSticker(sticker: Sticker, @Sticker.Position position: Int): StickerView {
        Log.d("LAM", "addSticker: ")
        post { addStickerImmediately(sticker, position) }
        return this
    }

    protected fun addStickerImmediately(sticker: Sticker, @Sticker.Position position: Int) {
        setStickerPosition(sticker, position);
        val scaleFactor: Float
        val widthScaleFactor: Float
        val heightScaleFactor: Float
        widthScaleFactor = width / sticker.getDrawable().getIntrinsicWidth() as Float
        heightScaleFactor = height.getDrawable().getIntrinsicHeight() as Float
        scaleFactor =
            if (widthScaleFactor > heightScaleFactor) heightScaleFactor else widthScaleFactor;
        if (sticker is DrawableSticker) {
            sticker.getMatrix().postScale(scaleFactor / 4, scaleFactor / 4, width / 2f, height / 2f)
        } else if (sticker is BitmapSticker) {
            val displayMetrics = DisplayMetrics()
            (context as? Activity)?.windowManager?.defaultDisplay?.getMetrics(displayMetrics)
            var width = displayMetrics.widthPixels
            var targetWidth = width / 3f
            var originalWidth = sticker.getWidth()
            var scale = (targetWidth.toFloat().div(originalWidth.toFloat())).toFloat()
            sticker.getMatrix().postScale(scale, scale, width / 2f, height / 2f)
        } else {
            sticker.getMatrix()
                .postScale(scaleFactor / 2, scaleFactor / 2, getWidth() / 2, getHeight() / 2);
        }
        handlingSticker = sticker
        stickers.add(sticker)
        if (currentSticker < stickers.size) {
            stickers[currentSticker].isSelected = false
        } else {
            stickers[stickers.size - 1].isSelected = false
        }
        if (onStickerOperationListener != null) {
            onStickerOperationListener!!.onStickerAdded(sticker)
        }
        updatePositionSticker();
        invalidate();

    }

    private fun updatePositionSticker() {
        try {
            if (handlingSticker is TextSticker && (handlingSticker as TextSticker).getCurve() != 0) {
                handlingSticker.getMappedCenterPointCurve(
                    currentCenterPoint,
                    point,
                    tmp,
                    (handlingSticker as TextSticker).getTextRectCurve()
                )
                x =
                    handlingSticker?.getMappedCenterPointCurve((handlingSticker as TextSticker).getTextRectCurve())?.x
                y =
                    handlingSticker?.getMappedCenterPointCurve((handlingSticker as TextSticker).getTextRectCurve())?.y
            } else {
                x = handlingSticker.getMappedCenterPoint().x
                y = handlingSticker.getMappedCenterPoint().y
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun setStickerPosition(sticker: Sticker, @Sticker.Position position: Int) {
        var offsetX: Float = width - sticker.getWidth()
        var offsetY: Float = height - sticker.getHeight()
        if ((position and Sticker.Position.TOP) > 0) {
            offsetY /= 4f
        } else if ((position and Sticker.Position.BOTTOM) > 0) {
            offsetY *= 3f / 4f
        } else {
            offsetY /= 2f
        }
        if ((position and Sticker.Position.LEFT) > 0) {
            offsetX /= 4f
        } else if ((position and Sticker.Position.RIGHT) > 0) {
            offsetX *= 3f / 4f
        } else {
            offsetX /= 2f
        }
        sticker.getMatrix().postTranslate(offsetX, offsetY)
    }

    fun getStickerPoints2(sticker: Sticker?, dst: FloatArray) {
        if (sticker == null) {
            Arrays.fill(dst, 0f)
            return
        }
        (sticker as TextSticker).getBoundPointCurve(bounds)
        sticker.getMappedPoints(dst, bounds)

    }

    fun save(
        context: Context,
        file: File,
        setWallpaper: Boolean,
        listener: StickerUtils.ProgressListener
    ): String {
        try {
            val path = StickerUtils.saveImageToGallery(getContext(), file, createBitmap(), listener)
            if (setWallpaper && HawkHelper.isWallPaperAuto()) {
                var bmOptions = BitmapFactory.Options()
                val bitmap = BitmapFactory.decodeFile(file.path, bmOptions)
                val wallpaperManager =
                    WallpaperManager.getInstance(context.applicationContext)
                try {
                    wallpaperManager.setBitmap(bitmap)
                } catch (e: IOException) {
                    Log.e("StickerView", "Failed", e)
                } catch (e: NullPointerException) {
                    Log.e("StickerView", "Failed", e)
                }
            }
            return path
        } catch (e: IllegalArgumentException) {
            Log.e("StickerView", "Failed", e)
        } catch (e: IllegalStateException) {
            Log.e("StickerView", "Failed", e)
        }
        return ""
    }

    fun saveImage(context: Context, folderName: String): String {
        return StickerUtils.saveImageToExternalFileDir(context, createBitmapForSave(), folderName)
    }

    fun createBitmap(): Bitmap {
        if (isDrawSticker()) {
            handlingSticker = null
        }
        if (currentSticker < stickers.size) {
            stickers[currentSticker].isSelected(false)
        }
        var bitmap: Bitmap
        try {
            bitmap = Bitmap.createBitmap(getWidth(), getHeight(), Bitmap.Config.ARGB_8888);
            var canvas = Canvas(bitmap);
            this.draw(canvas);
        } catch (error: OutOfMemoryError) {
            AnalyticsManager.getInstance()
                .trackEvent(Event("OUTOFMEMORY_CREATEBITMAP",Bundle ()));
            var height: Int = 300 * getWidth() / getHeight();
            bitmap = Bitmap.createBitmap(300, height, Bitmap.Config.ARGB_8888);
            var canvas = Canvas(bitmap);
            this.draw(canvas);
        } catch (error: Exception) {
            bitmap = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
            var canvas = Canvas(bitmap);
            var paint = Paint();
            paint.setColor(Color.BLACK);
            canvas.drawRect(0F, 0F, 300f, 300f, paint);
        }
        return bitmap
    }

    fun getStickerCount(): Int {
        return stickers.size
    }

    fun isNoneSticker(): Boolean {
        return getStickerCount() == 0
    }

    fun isLocked(): Boolean {
        return locked
    }

    fun isDisableClick(): Boolean {
        return locked
    }

    fun setDisableClick(disableClick: Boolean) {
        this.disableClick = disableClick
    }

    fun setLocked(locked: Boolean): StickerView {
        this.locked = locked
        invalidate()
        return this
    }

    fun setMinClickDelayTime(minClickDelayTime: Int): StickerView {
        this.minClickDelayTime = minClickDelayTime
        return this
    }

    fun getMinClickDelayTime(): Int {
        return minClickDelayTime
    }

    fun isConstrained(): Boolean {
        return constrained
    }

    fun setConstrained(constrained: Boolean): StickerView {
        this.constrained = constrained
        postInvalidate()
        return this
    }


    fun setOnStickerOperationListener(onStickerOperationListener: OnStickerOperationListener?): StickerView {
        this.onStickerOperationListener = onStickerOperationListener
        return this
    }


    fun getOnStickerOperationListener(): OnStickerOperationListener? {
        return onStickerOperationListener
    }


    fun getCurrentSticker(): Sticker? {
        return handlingSticker!!
    }


    fun getIcons(): List<BitmapStickerIcon> {
        return icons
    }

    fun setIcons(icons: List<BitmapStickerIcon>) {
        this.icons.clear()
        Log.d("LAM", "setIcons: " + icons.size)
        this.icons.addAll(icons);
        invalidate()
    }

    private fun stickerCheck() {
        if (handlingSticker != null) {
            if (currentSticker < stickers.size) {
                stickers[currentSticker].isSelected = true
            }
            if (oldSticker != currentSticker && oldSticker < stickers.size) {
                stickers[oldSticker].isSelected = false
            }
        } else {
            if (currentSticker < stickers.size) {
                stickers[currentSticker].isSelected = false

            }
        }

    }

    interface OnStickerOperationListener {
        fun onStickerAdded(sticker: Sticker)

        fun onStickerClicked(sticker: Sticker)

        fun onStickerDeleted(sticker: Sticker)

        fun onStickerDragFinished(sticker: Sticker)

        fun onStickerTouchedDown(sticker: Sticker)

        fun onStickerZoomFinished(sticker: Sticker)

        fun onStickerFlipped(sticker: Sticker)

        fun onStickerDoubleTapped(sticker: Sticker)

        fun onSizeChange(w: Int, h: Int, oldW: Int, oldH: Int)
    }

    fun caculateRangerLockSticker(sticker: Sticker) {
        val dx: Float
        if (sticker is TextSticker && (sticker as TextSticker).getCurve() !== 0) {
            sticker.getMappedCenterPointCurve(
                currentCenterPoint,
                point,
                tmp,
                (sticker as TextSticker).getTextRectCurve()
            );
        } else {
            sticker.getMappedCenterPoint(currentCenterPoint, point, tmp);
        }
        var dy: Float = 0f
        if (this.currentCenterPoint.x <= ((width.toFloat()) / 2.0f) - 15.0f || this.currentCenterPoint.x >= ((width.toFloat()) / 2.0f) + 15.0f) {
            this.allowShowLineHorizon = false
            dx = 0f
        } else {
            dx = (width.toFloat() / 2f) - this.currentCenterPoint.x
            this.allowShowLineHorizon = true
        }
        if (this.currentCenterPoint.y <= ((height.toFloat()) / 2.0f) - 15.0f || this.currentCenterPoint.y >= ((height.toFloat()) / 2.0f) + 15.0f) {
            this.allowShowLineVertical = false;
        } else {
            dy = ((height.toFloat()) / 2.0f) - this.currentCenterPoint.y;
            this.allowShowLineVertical = true;
        }
        sticker.getMatrix().postTranslate(dx, dy);
    }

}








