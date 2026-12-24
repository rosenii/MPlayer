import CommonCrypto
import Foundation
import shared

/// AES-128-CBC decryption for encrypted HLS segments, using CommonCrypto (no extra framework needed on iOS).
final class NativeHlsCrypto: NSObject, HlsCryptoBridge {
    static let shared = NativeHlsCrypto()

    func decryptAes128Cbc(data: NSData, key: NSData, iv: NSData) -> NSData? {
        guard key.length == kCCKeySizeAES128, iv.length == kCCBlockSizeAES128, data.length > 0 else { return nil }
        var output = Data(count: data.length + kCCBlockSizeAES128)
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
                            data.length,
                            outBytes.baseAddress,
                            outBytes.count,
                            &outLength
                        )
                    }
                }
            }
        }
        guard status == kCCSuccess else { return nil }
        return Data(output.prefix(outLength)) as NSData
    }
}
