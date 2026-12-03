#if canImport(SwiftUI)
import SwiftUI
import IraqiEduSharedClient

@available(iOS 16.0, macOS 13.0, *)
@MainActor
public final class IraqiEduViewModel: ObservableObject {
    @Published public var leaderboard: LeaderboardResponse?
    @Published public var selectedScope: LeaderboardScope = .grade
    @Published public var errorMessage: String?
    @Published public var isLoading = false

    private let client: IraqiEduApiClient

    public init(baseURL: String) throws {
        self.client = try IraqiEduApiClient(baseURLString: baseURL)
    }

    public func loadLeaderboard(gradeCode: String = "G06_PRE", branchCode: String = "SCIENTIFIC") async {
        isLoading = true
        errorMessage = nil
        do {
            leaderboard = try await client.fetchLeaderboard(
                scope: selectedScope,
                gradeCode: gradeCode,
                branchCode: branchCode
            )
        } catch {
            errorMessage = error.localizedDescription
        }
        isLoading = false
    }
}

@available(iOS 16.0, macOS 13.0, *)
public struct IraqiEduRootView: View {
    @StateObject private var vm: IraqiEduViewModel

    public init(baseURL: String = "https://api.iraqiedu.example") {
        _vm = StateObject(wrappedValue: try! IraqiEduViewModel(baseURL: baseURL))
    }

    public var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                if vm.isLoading {
                    ProgressView("جارٍ تحميل البيانات...")
                } else if let board = vm.leaderboard {
                    Text(board.cohortSummaryAr)
                        .font(.headline)
                    List(board.items) { entry in
                        HStack {
                            Text("#\(entry.rank)")
                                .foregroundColor(.teal)
                                .bold()
                            Text(entry.displayNameAr)
                            Spacer()
                            Text("\(entry.weightedPoints) نقطة")
                                .foregroundColor(.secondary)
                        }
                    }
                } else if let err = vm.errorMessage {
                    Text(err).foregroundColor(.red)
                }
            }
            .environment(\.layoutDirection, .rightToLeft)
            .navigationTitle("التعليم العراقي")
            .task { await vm.loadLeaderboard() }
        }
    }
}
#endif
