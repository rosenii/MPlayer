import CommonCrypto
import Foundation
import shared

/// AES-128-CBC decryption for encrypted HLS segments, using CommonCrypto (no extra framework needed on iOS).
final class NativeHlsCrypto: NSObject, HlsCryptoBridge {
    static let shared = NativeHlsCrypto()

    func decryptAes128Cbc(data: Data, key: Data, iv: Data) -> Data? {
        guard key.count == kCCKeySizeAES128, iv.count == kCCBlockSizeAES128, !data.isEmpty else { return nil }
        var output = Data(count: data.count + kCCBlockSizeAES128)
        var outLength = 0
        let status: CCCryptorStatus = output.withUnsafeMutableBytes { outBytes in
            data.withUnsafeBytes { dataBytes in
                key.withUnsafeBytes { keyBytes in
                    iv.withUnsafeBytes { ivBytes in
                        CCCrypt(
                            CCOperation(kCCDecrypt),
                            CCAlgorithm(kCCAlgorithmAES),
                            CCOptions(kCCOptionPKCS7Padding),
                            keyBytes.baseAddress,
                            kCCKeySizeAES128,
                            ivBytes.baseAddress,
                            dataBytes.baseAddress,
                            data.count,
                            outBytes.baseAddress,
                            outBytes.count,
                            &outLength
                        )
                    }
                }
            }
        }
        guard status == kCCSuccess else { return nil }
        return Data(output.prefix(outLength))
    }
}
