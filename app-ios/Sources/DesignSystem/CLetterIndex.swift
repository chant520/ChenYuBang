import SwiftUI
import CangyuTokens

/// 右侧字母索引条（全页稿 v2 P03）：12pt、行高 20pt、宽 24pt；
/// 选中的字母为 accent/700 且底 tintbg，未选为 text3。
///
/// 几何无对应令牌：10pt 字号 × 1.45 行高 ≈ 15pt，触摸端抬高到 20pt（与 Android CLetterIndex 一致）。
public struct CLetterIndex: View {
    @Environment(\.colorScheme) private var colorScheme

    private static let columnWidth: CGFloat = 24
    private static let rowHeight: CGFloat = 20

    private let letters: [String]
    private let selected: String?
    private let onSelect: (String) -> Void

    public init(letters: [String], selected: String?, onSelect: @escaping (String) -> Void) {
        self.letters = letters
        self.selected = selected
        self.onSelect = onSelect
    }

    /// 触点 y → 最近字母行中心（行高 20pt、spacing 0，首行中心 y=10）；clamp 到数组范围。
    private static func nearestIndex(offsetY: CGFloat, count: Int) -> Int? {
        guard count > 0 else { return nil }
        let raw = Int(((offsetY - rowHeight / 2) / rowHeight).rounded())
        return min(max(raw, 0), count - 1)
    }

    public var body: some View {
        let colors = CangyuTheme.colors(for: colorScheme)
        return VStack(spacing: 0) {
            ForEach(letters, id: \.self) { letter in
                Button {
                    onSelect(letter)
                } label: {
                    Text(letter)
                        .font(.system(size: Tokens.Font.n12, weight: letter == selected ? .bold : .regular))
                        .foregroundStyle(letter == selected ? colors.accent : colors.text3)
                        .frame(width: Self.columnWidth, height: Self.rowHeight)
                        .background(
                            RoundedRectangle(cornerRadius: Tokens.Radius.r4)
                                .fill(letter == selected ? colors.tintbg : Color.clear)
                        )
                }
                .buttonStyle(CPressDimStyle())
                .accessibilityLabel("首字母 \(letter)")
                .accessibilityAddTraits(letter == selected ? .isSelected : [])
            }
        }
        // 整列同高、44pt 宽透明命中层覆盖视觉行：触点按最近中心选字母。
        // 覆盖层吃掉全部触摸，Button 仅承载 VoiceOver 激活，避免重复触发。
        .overlay(
            Rectangle()
                .fill(Color.clear)
                .frame(width: Tokens.Space.hitMin)
                .contentShape(Rectangle())
                // onTapGesture 带坐标的重载需 iOS 17；DragGesture(minimumDistance: 0) 兼容 iOS 15。
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onEnded { value in
                            guard let index = Self.nearestIndex(
                                offsetY: value.location.y,
                                count: letters.count
                            ) else { return }
                            onSelect(letters[index])
                        }
                )
                .accessibilityHidden(true)
        )
    }
}
